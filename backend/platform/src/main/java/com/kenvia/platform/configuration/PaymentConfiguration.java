package com.kenvia.platform.configuration;

import com.kenvia.api.event.DomainEventPublisher;
import com.kenvia.api.notification.ConversationNotifier;
import com.kenvia.api.payment.PaymentPort;
import com.kenvia.platform.configuration.properties.PaymentProperties;
import com.kenvia.platform.core.gateway.ChargeGateway;
import com.kenvia.platform.core.gateway.ConversationGateway;
import com.kenvia.platform.core.gateway.PaymentProviderGateway;
import com.kenvia.platform.core.gateway.PanelNotificationGateway;
import com.kenvia.platform.core.gateway.TenantGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;
import com.kenvia.platform.core.gateway.VerticalRegistryGateway;
import com.kenvia.platform.core.usecase.event.VerticalEventDispatcher;
import com.kenvia.platform.core.usecase.messaging.NotifyConversationUseCase;
import com.kenvia.platform.core.usecase.messaging.OutboundMessageSender;
import com.kenvia.platform.core.usecase.messaging.StaffNotifier;
import com.kenvia.platform.core.usecase.payment.ChargeCustomerUseCase;
import com.kenvia.platform.core.usecase.payment.ProcessPaymentNotificationUseCase;
import com.kenvia.platform.dataprovider.payment.UnconfiguredPaymentGateway;
import com.kenvia.platform.dataprovider.payment.mercadopago.MercadoPagoPaymentGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.ClientHttpRequestFactorySettings;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.time.Clock;

/**
 * Phase 4 (ADR 0008): payments behind {@link PaymentProviderGateway} (Mercado Pago), the ports verticals use
 * ({@link PaymentPort}, {@link ConversationNotifier}) and the domain event dispatcher ({@link DomainEventPublisher}).
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(PaymentProperties.class)
public class PaymentConfiguration {

    private static final Logger log = LoggerFactory.getLogger(PaymentConfiguration.class);

    @Bean
    @ConditionalOnMissingBean(PaymentProviderGateway.class)
    PaymentProviderGateway paymentProviderGateway(PaymentProperties properties, Clock clock) {
        PaymentProperties.MercadoPago mp = properties.mercadopago();
        if (!mp.configured()) {
            log.warn("MERCADOPAGO_ACCESS_TOKEN not set: Pix and card links are unavailable");
            return new UnconfiguredPaymentGateway();
        }
        if (properties.mercadoPagoWebhookUrl() == null) {
            log.warn("kenvia.payments.webhook-base-url not set: payments only update through the webhook configured "
                    + "in the Mercado Pago panel");
        }
        RestClient client = RestClient.builder()
                .baseUrl(mp.baseUrl())
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + mp.accessToken())
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .requestFactory(ClientHttpRequestFactoryBuilder.detect().build(ClientHttpRequestFactorySettings
                        .defaults().withConnectTimeout(mp.timeout()).withReadTimeout(mp.timeout())))
                .build();
        return new MercadoPagoPaymentGateway(client, properties.mercadoPagoWebhookUrl(), mp.payerEmailTemplate(),
                mp.pixExpiration(), mp.cardLinkExpiration(), clock);
    }

    /** Delivers events to the tenant's vertical; the registry is resolved lazily (verticals publish events too). */
    @Bean
    DomainEventPublisher domainEventPublisher(TenantGateway tenants, ObjectProvider<VerticalRegistryGateway> verticals,
                                              TransactionGateway tx, PanelNotificationGateway panel) {
        return new VerticalEventDispatcher(tenants, verticals::getObject, tx, panel);
    }

    @Bean
    PaymentPort paymentPort(ChargeGateway charges, PaymentProviderGateway provider, TransactionGateway tx,
                            Clock clock) {
        return new ChargeCustomerUseCase(charges, provider, tx, clock);
    }

    @Bean
    ProcessPaymentNotificationUseCase processPaymentNotificationUseCase(PaymentProviderGateway provider,
                                                                        ChargeGateway charges, TransactionGateway tx,
                                                                        DomainEventPublisher events, Clock clock) {
        return new ProcessPaymentNotificationUseCase(provider, charges, tx, events, clock);
    }

    @Bean
    ConversationNotifier conversationNotifier(ConversationGateway conversations, OutboundMessageSender sender,
                                              StaffNotifier staff, TransactionGateway tx) {
        return new NotifyConversationUseCase(conversations, sender, staff, tx);
    }
}
