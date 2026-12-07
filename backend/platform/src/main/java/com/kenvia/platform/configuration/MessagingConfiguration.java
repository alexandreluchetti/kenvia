package com.kenvia.platform.configuration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kenvia.platform.configuration.properties.ConversationProperties;
import com.kenvia.platform.configuration.properties.LlmProperties;
import com.kenvia.platform.configuration.properties.MessagingProperties;
import com.kenvia.platform.core.domain.messaging.DebouncePolicy;
import com.kenvia.platform.core.gateway.AdminPhoneGateway;
import com.kenvia.platform.core.gateway.ConversationGateway;
import com.kenvia.platform.core.usecase.messaging.AdminConversationResponder;
import org.springframework.beans.factory.annotation.Qualifier;
import com.kenvia.platform.core.gateway.MessageEventPublisherGateway;
import com.kenvia.platform.core.gateway.MessageGateway;
import com.kenvia.platform.core.gateway.MessagingChannelGateway;
import com.kenvia.platform.core.gateway.MessagingGateway;
import com.kenvia.platform.core.gateway.PanelNotificationGateway;
import com.kenvia.platform.core.gateway.TenantGateway;
import com.kenvia.platform.core.usecase.messaging.ConversationPanelUseCases;
import com.kenvia.platform.core.gateway.TransactionGateway;
import com.kenvia.platform.core.gateway.WebhookReceiptGateway;
import com.kenvia.platform.core.usecase.messaging.ConnectMessagingChannelUseCase;
import com.kenvia.platform.core.usecase.messaging.ConversationResponder;
import com.kenvia.platform.core.usecase.messaging.CustomerConversationResponder;
import com.kenvia.platform.core.usecase.messaging.OutboundMessageSender;
import com.kenvia.platform.core.usecase.messaging.StaffNotifier;
import com.kenvia.platform.core.usecase.agent.AgentRunner;
import com.kenvia.platform.core.gateway.VerticalRegistryGateway;
import com.kenvia.platform.core.usecase.messaging.ProcessDueConversationsUseCase;
import com.kenvia.platform.core.usecase.messaging.ReceiveWebhookMessageUseCase;
import com.kenvia.platform.core.usecase.messaging.RegisterInboundMessageUseCase;
import com.kenvia.platform.core.usecase.messaging.SendOutboundMessageUseCase;
import com.kenvia.platform.core.usecase.messaging.UpdateChannelConnectionUseCase;
import com.kenvia.platform.dataprovider.kafka.KafkaMessageEventPublisher;
import com.kenvia.platform.dataprovider.messaging.evolution.EvolutionMessagingGateway;
import com.kenvia.platform.entrypoint.scheduler.ConversationDebounceScheduler;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.ClientHttpRequestFactorySettings;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.util.backoff.ExponentialBackOff;
import org.springframework.web.client.RestClient;

import java.time.Clock;

/**
 * Phase 1 messaging pipeline:
 * webhook -> messages.inbound -> conversation store + debounce -> responder -> messages.outbound -> provider.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@EnableConfigurationProperties({MessagingProperties.class, ConversationProperties.class})
public class MessagingConfiguration {

    static final String DLT_SUFFIX = ".dlt";
    public static final String CUSTOMER_RESPONDER = "customerResponder";

    // ---- topics and consumer error handling -------------------------------------------------------------

    @Bean
    KafkaAdmin.NewTopics messagingTopics(MessagingProperties properties) {
        MessagingProperties.Topics t = properties.topics();
        return new KafkaAdmin.NewTopics(
                topic(t.inbound(), t), topic(t.outbound(), t),
                topic(t.inbound() + DLT_SUFFIX, t), topic(t.outbound() + DLT_SUFFIX, t));
    }

    private static NewTopic topic(String name, MessagingProperties.Topics t) {
        return TopicBuilder.name(name).partitions(t.partitions()).replicas(t.replicas()).build();
    }

    /** Retries with backoff, then parks the record in {@code <topic>.dlt} (same partition). */
    @Bean
    CommonErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafkaTemplate) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate,
                (record, ex) -> new TopicPartition(record.topic() + DLT_SUFFIX, record.partition()));
        ExponentialBackOff backOff = new ExponentialBackOff(1_000, 2.0);
        backOff.setMaxElapsedTime(15_000);
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, backOff);
        handler.addNotRetryableExceptions(IllegalArgumentException.class);
        return handler;
    }

    @Bean
    MessageEventPublisherGateway messageEventPublisher(KafkaTemplate<String, String> kafkaTemplate, ObjectMapper json,
                                                       MessagingProperties properties) {
        MessagingProperties.Topics t = properties.topics();
        return new KafkaMessageEventPublisher(kafkaTemplate, json, t.inbound(), t.outbound(), t.sendTimeout());
    }

    // ---- provider -------------------------------------------------------------------------------------

    @Bean
    @ConditionalOnProperty(name = "kenvia.messaging.provider", havingValue = "EVOLUTION", matchIfMissing = true)
    MessagingGateway evolutionMessagingGateway(MessagingProperties properties) {
        MessagingProperties.Evolution evolution = properties.evolution();
        if (evolution.apiKey() == null || evolution.apiKey().isBlank()) {
            throw new IllegalStateException("kenvia.messaging.evolution.api-key (EVOLUTION_API_KEY) must be set");
        }
        RestClient client = RestClient.builder()
                .baseUrl(evolution.baseUrl())
                .defaultHeader("apikey", evolution.apiKey())
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .requestFactory(ClientHttpRequestFactoryBuilder.detect().build(ClientHttpRequestFactorySettings.defaults()
                        .withConnectTimeout(evolution.timeout()).withReadTimeout(evolution.timeout())))
                .build();
        return new EvolutionMessagingGateway(client, (int) properties.typingDelay().toMillis());
    }

    // ---- use cases ------------------------------------------------------------------------------------

    @Bean
    DebouncePolicy debouncePolicy(ConversationProperties properties) {
        return new DebouncePolicy(properties.debounce().window(), properties.debounce().maxWait());
    }

    @Bean
    OutboundMessageSender outboundMessageSender(MessageGateway messages, ConversationGateway conversations,
                                                MessageEventPublisherGateway publisher, PanelNotificationGateway panel,
                                                TransactionGateway tx, Clock clock) {
        return new OutboundMessageSender(messages, conversations, publisher, panel, tx, clock);
    }

    @Bean
    StaffNotifier staffNotifier(AdminPhoneGateway adminPhones, ConversationGateway conversations,
                                OutboundMessageSender sender, TransactionGateway tx, Clock clock) {
        return new StaffNotifier(adminPhones, conversations, sender, tx, clock);
    }

    /** Customer-facing responder: the AI attendant (vertical prompt + customer tools). */
    @Bean(CUSTOMER_RESPONDER)
    ConversationResponder customerResponder(TenantGateway tenants, VerticalRegistryGateway verticals,
                                            MessageGateway messages, AgentRunner agentRunner,
                                            LlmProperties llmProperties, ConversationGateway conversations,
                                            StaffNotifier staff, TransactionGateway tx,
                                            PanelNotificationGateway panel, Clock clock) {
        return new CustomerConversationResponder(tenants, verticals, messages, agentRunner,
                llmProperties.historyMessages(), conversations, staff, tx, panel, clock);
    }

    @Bean
    ReceiveWebhookMessageUseCase receiveWebhookMessageUseCase(MessagingChannelGateway channels,
                                                              WebhookReceiptGateway receipts,
                                                              MessageEventPublisherGateway publisher,
                                                              TransactionGateway tx, Clock clock) {
        return new ReceiveWebhookMessageUseCase(channels, receipts, publisher, tx, clock);
    }

    @Bean
    ConversationPanelUseCases conversationPanelUseCases(ConversationGateway conversations, MessageGateway messages,
                                                        AdminPhoneGateway adminPhones, OutboundMessageSender sender,
                                                        PanelNotificationGateway panel, TransactionGateway tx,
                                                        Clock clock) {
        return new ConversationPanelUseCases(conversations, messages, adminPhones, sender, panel, tx, clock);
    }

    @Bean
    UpdateChannelConnectionUseCase updateChannelConnectionUseCase(MessagingChannelGateway channels,
                                                                  TransactionGateway tx) {
        return new UpdateChannelConnectionUseCase(channels, tx);
    }

    @Bean
    RegisterInboundMessageUseCase registerInboundMessageUseCase(ConversationGateway conversations,
                                                                MessageGateway messages, TransactionGateway tx,
                                                                DebouncePolicy debounce, PanelNotificationGateway panel,
                                                                Clock clock) {
        return new RegisterInboundMessageUseCase(conversations, messages, tx, debounce, panel, clock);
    }

    @Bean
    ProcessDueConversationsUseCase processDueConversationsUseCase(ConversationGateway conversations,
                                                                  MessageGateway messages,
                                                                  OutboundMessageSender sender,
                                                                  @Qualifier(CUSTOMER_RESPONDER)
                                                                  ConversationResponder customerResponder,
                                                                  AdminConversationResponder adminResponder,
                                                                  AdminPhoneGateway adminPhones,
                                                                  TransactionGateway tx, Clock clock,
                                                                  ConversationProperties properties) {
        return new ProcessDueConversationsUseCase(conversations, messages, sender, customerResponder,
                adminResponder, adminPhones, tx, clock, properties.debounce().batchSize(),
                properties.debounce().retryDelay());
    }

    @Bean
    SendOutboundMessageUseCase sendOutboundMessageUseCase(MessageGateway messages, ConversationGateway conversations,
                                                          MessagingChannelGateway channels, MessagingGateway messaging,
                                                          TransactionGateway tx, PanelNotificationGateway panel,
                                                          Clock clock) {
        return new SendOutboundMessageUseCase(messages, conversations, channels, messaging, tx, panel, clock);
    }

    @Bean
    ConnectMessagingChannelUseCase connectMessagingChannelUseCase(TenantGateway tenants,
                                                                  MessagingChannelGateway channels,
                                                                  MessagingGateway messaging, TransactionGateway tx,
                                                                  Clock clock, MessagingProperties properties) {
        return new ConnectMessagingChannelUseCase(tenants, channels, messaging, tx, clock, properties.provider(),
                properties.evolutionWebhookUrl());
    }

    /**
     * Scheduler of the {@code @Scheduled} jobs. Named "taskScheduler" so Spring picks it over the WebSocket broker's
     * own scheduler: a slow agent turn must never delay the panel's heartbeats.
     */
    @Bean(name = "taskScheduler")
    ThreadPoolTaskScheduler taskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(2);
        scheduler.setThreadNamePrefix("kenvia-scheduler-");
        return scheduler;
    }

    @Bean
    @ConditionalOnProperty(name = "kenvia.conversation.debounce.scheduler-enabled", havingValue = "true",
            matchIfMissing = true)
    ConversationDebounceScheduler conversationDebounceScheduler(ProcessDueConversationsUseCase processDue) {
        return new ConversationDebounceScheduler(processDue);
    }
}
