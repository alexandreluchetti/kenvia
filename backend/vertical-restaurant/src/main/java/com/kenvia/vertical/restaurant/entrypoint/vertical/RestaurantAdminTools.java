package com.kenvia.vertical.restaurant.entrypoint.vertical;

import com.kenvia.api.vertical.ToolContext;
import com.kenvia.api.vertical.ToolDefinition;
import com.kenvia.api.vertical.ToolResult;
import com.kenvia.capabilities.core.domain.catalog.Menu;
import com.kenvia.capabilities.core.domain.catalog.MenuDraft;
import com.kenvia.capabilities.core.domain.catalog.MenuItem;
import com.kenvia.capabilities.core.exception.CatalogException;
import com.kenvia.capabilities.core.usecase.catalog.BusinessProfileUseCases;
import com.kenvia.capabilities.core.usecase.catalog.MenuDraftUseCases;
import com.kenvia.capabilities.core.usecase.catalog.MenuUseCases;
import com.kenvia.vertical.restaurant.core.domain.Confirmation;
import com.kenvia.vertical.restaurant.core.domain.MenuText;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * Tools of the WhatsApp admin agent for restaurants. Updating the menu is a two-step flow enforced by code:
 * {@code propose_menu} stores a draft and returns a summary built by code; {@code confirm_menu} only publishes when
 * the administrator's latest message is an explicit "ok".
 */
class RestaurantAdminTools {

    static final String GET_MENU = "get_menu";
    static final String PROPOSE_MENU = "propose_menu";
    static final String CONFIRM_MENU = "confirm_menu";
    static final String DISCARD_MENU = "discard_menu";

    private final MenuUseCases menus;
    private final MenuDraftUseCases drafts;
    private final BusinessProfileUseCases profiles;

    RestaurantAdminTools(MenuUseCases menus, MenuDraftUseCases drafts, BusinessProfileUseCases profiles) {
        this.menus = menus;
        this.drafts = drafts;
        this.profiles = profiles;
    }

    List<ToolDefinition> definitions() {
        return List.of(
                new ToolDefinition(GET_MENU,
                        "Mostra o cardápio já salvo de uma data. Sem data, usa a data de hoje.",
                        """
                        {"type":"object","properties":{
                          "date":{"type":"string","description":"Data no formato AAAA-MM-DD (opcional)."}}}
                        """, safe(this::getMenu)),
                new ToolDefinition(PROPOSE_MENU,
                        """
                        Interpreta o cardápio enviado pelo administrador e o guarda como RASCUNHO, sem publicar. \
                        Sempre envie o cardápio COMPLETO da data (todos os itens). Se o mesmo preço por tamanho \
                        vale para todos os pratos, repita as opções em cada item. Devolve o resumo que deve ser \
                        mostrado ao administrador para confirmação.""",
                        """
                        {"type":"object","properties":{
                          "date":{"type":"string","description":"Data do cardápio no formato AAAA-MM-DD."},
                          "items":{"type":"array","description":"Pratos/produtos do cardápio.","items":{
                            "type":"object","properties":{
                              "name":{"type":"string","description":"Nome do prato, ex.: Frango assado."},
                              "description":{"type":"string","description":"Detalhes opcionais (acompanhamentos)."},
                              "options":{"type":"array","description":"Tamanhos/variações com preço.","items":{
                                "type":"object","properties":{
                                  "label":{"type":"string","description":"Ex.: P, M, G ou Único."},
                                  "price":{"type":"number","description":"Preço em reais, ex.: 18.5."}},
                                "required":["label","price"]}}},
                            "required":["name","options"]}},
                          "notes":{"type":"string","description":"Observações gerais opcionais."}},
                         "required":["date","items"]}
                        """, safe(this::proposeMenu)),
                new ToolDefinition(CONFIRM_MENU,
                        """
                        Publica o rascunho pendente como cardápio da data. Use SOMENTE quando a última mensagem \
                        do administrador confirmar explicitamente o resumo (ex.: "ok", "confirmo", "pode salvar").""",
                        "{\"type\":\"object\",\"properties\":{}}", safe(this::confirmMenu)),
                new ToolDefinition(DISCARD_MENU,
                        "Descarta o rascunho pendente quando o administrador desistir da alteração.",
                        "{\"type\":\"object\",\"properties\":{}}", safe(this::discardMenu)));
    }

    private ToolResult getMenu(ToolContext ctx, Map<String, Object> args) {
        LocalDate date = ToolArgs.date(args, "date", profiles.today());
        return menus.get(date)
                .map(menu -> ToolResult.ok(MenuText.menu(menu.date(), menu.items(), menu.notes())))
                .orElseGet(() -> ToolResult.ok("Não há cardápio salvo para " + MenuText.date(date) + "."));
    }

    private ToolResult proposeMenu(ToolContext ctx, Map<String, Object> args) {
        LocalDate today = profiles.today();
        LocalDate date = ToolArgs.date(args, "date", today);
        if (date.isBefore(today)) {
            return ToolResult.failure("A data " + MenuText.date(date) + " já passou. Confirme a data com o administrador.");
        }
        List<MenuItem> items = ToolArgs.menuItems(args);
        MenuDraft draft = drafts.propose(date, items, ToolArgs.string(args, "notes"), ctx.customerPhone());
        return ToolResult.ok("""
                Rascunho guardado (ainda NÃO publicado). Envie ao administrador exatamente o resumo abaixo e peça \
                para responder "ok" para salvar, ou dizer o que corrigir:

                """ + MenuText.menu(draft.date(), draft.items(), draft.notes()));
    }

    private ToolResult confirmMenu(ToolContext ctx, Map<String, Object> args) {
        if (drafts.pending().isEmpty()) {
            return ToolResult.failure("Não há cardápio aguardando confirmação. Peça ao administrador para enviar o cardápio.");
        }
        if (!Confirmation.isExplicitYes(ctx.latestUserText())) {
            return ToolResult.failure("""
                    O administrador ainda não confirmou explicitamente. Mostre o resumo novamente e peça para \
                    responder "ok" para salvar.""");
        }
        Menu menu = drafts.confirm();
        return ToolResult.ok("Cardápio de " + MenuText.date(menu.date()) + " salvo com " + menu.items().size()
                + " item(ns). Já está valendo para os clientes.");
    }

    private ToolResult discardMenu(ToolContext ctx, Map<String, Object> args) {
        return drafts.discard()
                ? ToolResult.ok("Rascunho descartado. Nada foi alterado no cardápio.")
                : ToolResult.ok("Não havia rascunho pendente.");
    }

    /** Business rule violations go back to the model as tool errors (it can ask the administrator to fix them). */
    private static com.kenvia.api.vertical.ToolHandler safe(BiFunction<ToolContext, Map<String, Object>, ToolResult> fn) {
        return (ctx, args) -> {
            try {
                return fn.apply(ctx, args);
            } catch (CatalogException e) {
                return ToolResult.failure(e.getMessage());
            }
        };
    }
}
