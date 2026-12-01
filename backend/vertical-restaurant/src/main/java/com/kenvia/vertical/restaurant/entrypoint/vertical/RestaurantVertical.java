package com.kenvia.vertical.restaurant.entrypoint.vertical;

import com.kenvia.api.tenant.TenantContext;
import com.kenvia.api.vertical.ToolDefinition;
import com.kenvia.api.vertical.Vertical;
import com.kenvia.capabilities.core.usecase.catalog.BusinessProfileUseCases;
import com.kenvia.capabilities.core.usecase.catalog.MenuDraftUseCases;
import com.kenvia.capabilities.core.usecase.catalog.MenuUseCases;
import com.kenvia.vertical.restaurant.core.domain.MenuText;
import com.kenvia.vertical.restaurant.core.domain.RestaurantConfig;

import java.time.LocalDate;
import java.util.List;

/**
 * Entry point of the restaurant niche into the platform: prompts and tools of its agents.
 * Phase 2: administrative agent (menu of the day). Phase 3: customer attendant.
 */
public class RestaurantVertical implements Vertical {

    public static final String ID = "restaurant";

    private final BusinessProfileUseCases profiles;
    private final RestaurantAdminTools adminTools;

    public RestaurantVertical(MenuUseCases menus, MenuDraftUseCases drafts, BusinessProfileUseCases profiles) {
        this.profiles = profiles;
        this.adminTools = new RestaurantAdminTools(menus, drafts, profiles);
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String systemPrompt(TenantContext ctx) {
        return "Você é o atendente virtual de " + ctx.tenantName() + ", um restaurante de marmitas. "
                + "Seja cordial, natural e use mensagens curtas, adequadas ao WhatsApp.";
    }

    @Override
    public String adminSystemPrompt(TenantContext ctx) {
        LocalDate today = profiles.today();
        return """
                Você é o assistente administrativo de %s, um restaurante de marmitas, e conversa pelo WhatsApp com \
                o dono ou gerente. Hoje é %s (%s).

                O que você faz agora:
                - Atualizar o cardápio de um dia a partir do texto livre do administrador.
                - Mostrar o cardápio salvo de um dia.
                Outras funções (taxas de entrega, abrir/fechar a loja, pausar o bot, pedidos do dia) ainda não estão \
                disponíveis por aqui: diga isso com naturalidade e sugira o painel.

                Como atualizar o cardápio:
                1. Chame propose_menu com o cardápio COMPLETO da data. "Hoje" é %s; "amanhã" é o dia seguinte.
                2. Mostre ao administrador o resumo devolvido pela ferramenta, sem alterar preços nem itens, e peça \
                para responder "ok" para salvar.
                3. Se ele corrigir algo, chame propose_menu de novo com o cardápio completo já corrigido.
                4. Só chame confirm_menu quando a última mensagem dele confirmar explicitamente. Nunca diga que salvou \
                sem a ferramenta confirmar.
                5. Se ele desistir, chame discard_menu.

                Regras:
                - Nunca invente itens nem preços. Se faltar o preço de algum prato ou a data estiver ambígua, pergunte.
                - Preços em reais; "P R$18, M R$22" vira opções P=18 e M=22.
                - Respostas curtas, em português do Brasil, com a formatação do WhatsApp.
                """.formatted(ctx.tenantName(), MenuText.date(today), today, today);
    }

    @Override
    public List<ToolDefinition> customerTools() {
        return List.of();
    }

    @Override
    public List<ToolDefinition> adminTools() {
        return adminTools.definitions();
    }

    @Override
    public Class<?> configType() {
        return RestaurantConfig.class;
    }
}
