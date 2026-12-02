package com.kenvia.vertical.restaurant.entrypoint.vertical;

import com.kenvia.api.payment.PaymentCharge;
import com.kenvia.api.vertical.ConversationAction;
import com.kenvia.api.vertical.ToolContext;
import com.kenvia.api.vertical.ToolDefinition;
import com.kenvia.api.vertical.ToolResult;
import com.kenvia.capabilities.core.domain.catalog.BusinessProfile;
import com.kenvia.capabilities.core.domain.catalog.Menu;
import com.kenvia.capabilities.core.domain.catalog.Money;
import com.kenvia.capabilities.core.domain.catalog.PaymentMethod;
import com.kenvia.capabilities.core.domain.ordering.Cart;
import com.kenvia.capabilities.core.domain.ordering.DeliveryAddress;
import com.kenvia.capabilities.core.domain.ordering.DeliveryFeeStatus;
import com.kenvia.capabilities.core.domain.ordering.Order;
import com.kenvia.capabilities.core.domain.ordering.PaymentChoice;
import com.kenvia.capabilities.core.exception.CatalogValidationException;
import com.kenvia.capabilities.core.usecase.ordering.CartUseCases;
import com.kenvia.vertical.restaurant.core.domain.MenuText;
import com.kenvia.vertical.restaurant.core.domain.OrderText;
import com.kenvia.vertical.restaurant.core.domain.PaymentText;
import com.kenvia.vertical.restaurant.core.usecase.RestaurantOrdering;
import com.kenvia.vertical.restaurant.core.usecase.RestaurantPayments;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Tools of the customer attendant. Every price, fee and total the model reads comes from these tools (built by
 * code); the rules (opening hours, menu items, accepted payments, explicit confirmation) are enforced in
 * {@link RestaurantOrdering}, not in the prompt.
 */
class RestaurantCustomerTools {

    static final String GET_BUSINESS_INFO = "get_business_info";
    static final String GET_TODAY_MENU = "get_today_menu";
    static final String ADD_TO_CART = "add_to_cart";
    static final String UPDATE_CART_ITEM = "update_cart_item";
    static final String REMOVE_FROM_CART = "remove_from_cart";
    static final String VIEW_CART = "view_cart";
    static final String SET_DELIVERY_ADDRESS = "set_delivery_address";
    static final String GET_DELIVERY_FEE = "get_delivery_fee";
    static final String SET_PAYMENT_METHOD = "set_payment_method";
    static final String CONFIRM_ORDER = "confirm_order";
    static final String CREATE_PAYMENT = "create_payment";
    static final String REQUEST_HUMAN = "request_human";

    private static final String NO_ARGS = "{\"type\":\"object\",\"properties\":{}}";

    private final RestaurantOrdering ordering;
    private final RestaurantPayments payments;

    RestaurantCustomerTools(RestaurantOrdering ordering, RestaurantPayments payments) {
        this.ordering = ordering;
        this.payments = payments;
    }

    List<ToolDefinition> definitions() {
        return List.of(
                new ToolDefinition(GET_BUSINESS_INFO,
                        "Dados do estabelecimento: nome, endereço, se está aberto agora, horários de funcionamento e "
                                + "formas de pagamento aceitas.",
                        NO_ARGS, SafeTool.of(this::businessInfo)),
                new ToolDefinition(GET_TODAY_MENU,
                        "Cardápio de hoje, com pratos, tamanhos e preços. Use antes de falar de qualquer prato ou preço.",
                        NO_ARGS, SafeTool.of(this::todayMenu)),
                new ToolDefinition(ADD_TO_CART,
                        """
                        Adiciona um prato do cardápio de hoje ao carrinho. Use o nome do prato e o tamanho/opção \
                        exatamente como aparecem no cardápio. O preço é sempre o do cardápio.""",
                        """
                        {"type":"object","properties":{
                          "item":{"type":"string","description":"Nome do prato, como no cardápio."},
                          "option":{"type":"string","description":"Tamanho/opção, como no cardápio (ex.: P, M, G)."},
                          "quantity":{"type":"integer","description":"Quantidade (padrão 1).","minimum":1},
                          "notes":{"type":"string","description":"Observação do cliente para este item (ex.: sem cebola)."}},
                         "required":["item"]}
                        """, SafeTool.of(this::addToCart)),
                new ToolDefinition(UPDATE_CART_ITEM,
                        "Altera a quantidade e/ou a observação de um item do carrinho, pelo número da linha no resumo.",
                        """
                        {"type":"object","properties":{
                          "line":{"type":"integer","description":"Número do item no resumo do carrinho (1, 2, ...)."},
                          "quantity":{"type":"integer","description":"Nova quantidade.","minimum":1},
                          "notes":{"type":"string","description":"Nova observação."}},
                         "required":["line"]}
                        """, SafeTool.of(this::updateItem)),
                new ToolDefinition(REMOVE_FROM_CART,
                        "Remove um item do carrinho, pelo número da linha no resumo.",
                        """
                        {"type":"object","properties":{
                          "line":{"type":"integer","description":"Número do item no resumo do carrinho (1, 2, ...)."}},
                         "required":["line"]}
                        """, SafeTool.of(this::removeItem)),
                new ToolDefinition(VIEW_CART,
                        """
                        Resumo do pedido com itens, taxa de entrega, total, endereço e pagamento, calculado pelo \
                        sistema. Quando o pedido estiver completo, mostre este resumo ao cliente e pergunte se pode \
                        confirmar.""",
                        NO_ARGS, SafeTool.of(this::viewCart)),
                new ToolDefinition(SET_DELIVERY_ADDRESS,
                        "Guarda o endereço de entrega e calcula a taxa pelo bairro.",
                        """
                        {"type":"object","properties":{
                          "street":{"type":"string","description":"Rua, número e complemento."},
                          "neighborhood":{"type":"string","description":"Bairro."},
                          "reference":{"type":"string","description":"Ponto de referência (opcional)."}},
                         "required":["street","neighborhood"]}
                        """, SafeTool.of(this::setAddress)),
                new ToolDefinition(GET_DELIVERY_FEE,
                        "Consulta a taxa de entrega de um bairro na tabela do estabelecimento.",
                        """
                        {"type":"object","properties":{
                          "neighborhood":{"type":"string","description":"Bairro."}},
                         "required":["neighborhood"]}
                        """, SafeTool.of(this::deliveryFee)),
                new ToolDefinition(SET_PAYMENT_METHOD,
                        """
                        Define a forma de pagamento: PIX, CARD_LINK (link de cartão) ou PAY_ON_DELIVERY (na entrega). \
                        Na entrega, informe se é em dinheiro e, se for, se o cliente precisa de troco e para quanto.""",
                        """
                        {"type":"object","properties":{
                          "method":{"type":"string","enum":["PIX","CARD_LINK","PAY_ON_DELIVERY"]},
                          "cash":{"type":"boolean","description":"Na entrega: true = dinheiro, false = cartão na maquininha."},
                          "change_for":{"type":"number","description":"Dinheiro: valor em reais da nota com que vai pagar (troco). Omitir se não precisa de troco."}},
                         "required":["method"]}
                        """, SafeTool.of(this::setPayment)),
                new ToolDefinition(CONFIRM_ORDER,
                        """
                        Confirma e registra o pedido. Use SOMENTE depois de mostrar o resumo do view_cart e o cliente \
                        responder confirmando explicitamente (ex.: "sim", "pode confirmar").""",
                        NO_ARGS, SafeTool.of(this::confirmOrder)),
                new ToolDefinition(CREATE_PAYMENT,
                        """
                        Envia de novo os dados de pagamento online (Pix copia e cola ou link de cartão) do último \
                        pedido do cliente. Use quando o cliente pedir o Pix/link de novo, disser que não recebeu ou \
                        que expirou. O confirm_order já envia o pagamento automaticamente.""",
                        NO_ARGS, SafeTool.of(this::createPayment)),
                new ToolDefinition(REQUEST_HUMAN,
                        """
                        Passa a conversa para uma pessoa do estabelecimento e pausa o atendimento automático. Use \
                        quando o cliente pedir, em reclamações, pedidos fora do padrão ou dúvidas que as ferramentas \
                        não respondem.""",
                        """
                        {"type":"object","properties":{
                          "reason":{"type":"string","description":"Motivo, em poucas palavras, para a equipe."}},
                         "required":["reason"]}
                        """, SafeTool.of(this::requestHuman)));
    }

    // ---- information ------------------------------------------------------------------------------------

    private ToolResult businessInfo(ToolContext ctx, Map<String, Object> args) {
        BusinessProfile profile = ordering.profile();
        String name = profile.displayName() != null ? profile.displayName() : ctx.tenant().tenantName();
        StringBuilder text = new StringBuilder(name).append('\n')
                .append(ordering.isOpenNow() ? "Aberto agora." : "Fechado agora.").append('\n')
                .append("Horários:\n").append(OrderText.openingHours(profile)).append('\n')
                .append("Formas de pagamento: ").append(OrderText.paymentMethods(ordering.acceptedPaymentMethods()))
                .append('.');
        if (profile.address() != null) {
            text.append("\nEndereço: ").append(profile.address());
        }
        if (profile.phone() != null) {
            text.append("\nTelefone: ").append(profile.phone());
        }
        return ToolResult.ok(text.toString());
    }

    private ToolResult todayMenu(ToolContext ctx, Map<String, Object> args) {
        boolean open = ordering.isOpenNow();
        Optional<Menu> menu = ordering.todayMenu();
        if (menu.isPresent()) {
            String text = MenuText.menu(menu.get().date(), menu.get().items(), menu.get().notes());
            return ToolResult.ok(open ? text : text + "\n\nAtenção: o estabelecimento está FECHADO agora e não "
                    + "aceita pedidos. Horários:\n" + OrderText.openingHours(ordering.profile()));
        }
        if (!open) {
            return ToolResult.ok("Não há cardápio de hoje e o estabelecimento está fechado agora. Horários:\n"
                    + OrderText.openingHours(ordering.profile()));
        }
        return ToolResult.ok("""
                O cardápio de hoje ainda não foi cadastrado. Diga ao cliente que você vai chamar uma pessoa da \
                equipe para atendê-lo. O atendimento automático foi pausado nesta conversa.""",
                new ConversationAction.HandOffToHuman("Cliente quer pedir, mas não há cardápio cadastrado para hoje."));
    }

    private ToolResult deliveryFee(ToolContext ctx, Map<String, Object> args) {
        String neighborhood = ToolArgs.string(args, "neighborhood");
        return ordering.deliveryFee(neighborhood)
                .map(fee -> ToolResult.ok("Taxa de entrega para " + fee.neighborhood() + ": "
                        + Money.format(fee.feeCents()) + "."))
                .orElseGet(() -> ToolResult.ok("O bairro \"" + neighborhood + "\" não está na tabela de taxas. "
                        + "O restaurante confirma a taxa com o cliente."));
    }

    // ---- cart -------------------------------------------------------------------------------------------

    private ToolResult addToCart(ToolContext ctx, Map<String, Object> args) {
        Integer quantity = ToolArgs.integer(args, "quantity");
        Cart cart = ordering.addItem(owner(ctx), ToolArgs.string(args, "item"), ToolArgs.string(args, "option"),
                quantity == null ? 1 : quantity, ToolArgs.string(args, "notes"));
        return cartChanged("Item adicionado.", cart);
    }

    private ToolResult updateItem(ToolContext ctx, Map<String, Object> args) {
        Integer line = requiredLine(args);
        Cart cart = ordering.updateItem(owner(ctx), line, ToolArgs.integer(args, "quantity"),
                ToolArgs.string(args, "notes"));
        return cartChanged("Item alterado.", cart);
    }

    private ToolResult removeItem(ToolContext ctx, Map<String, Object> args) {
        Cart cart = ordering.removeItem(owner(ctx), requiredLine(args));
        return cartChanged("Item removido.", cart);
    }

    private ToolResult setAddress(ToolContext ctx, Map<String, Object> args) {
        DeliveryAddress address = new DeliveryAddress(ToolArgs.string(args, "street"),
                ToolArgs.string(args, "neighborhood"), ToolArgs.string(args, "reference"));
        RestaurantOrdering.AddressResult result = ordering.setAddress(owner(ctx), address);
        if (result.feeKnown()) {
            return cartChanged("Endereço guardado. Taxa de entrega para " + address.neighborhood() + ": "
                    + Money.format(result.cart().deliveryFeeCents()) + ".", result.cart());
        }
        String who = ctx.customerName() == null ? ctx.customerPhone()
                : ctx.customerName() + " (" + ctx.customerPhone() + ")";
        return ToolResult.ok("""
                Endereço guardado. O bairro "%s" não está na tabela de taxas: diga ao cliente que o restaurante vai \
                confirmar a taxa de entrega com ele. O pedido pode seguir; a taxa fica "a confirmar".
                """.formatted(address.neighborhood()) + "\n" + OrderText.cartSummary(result.cart()),
                new ConversationAction.NotifyStaff("📍 *Taxa de entrega a confirmar*\nCliente: " + who
                        + "\nBairro: " + address.neighborhood() + " (não está na tabela de taxas)\nEndereço: "
                        + address.street() + "\n\nCombine a taxa com o cliente."));
    }

    private ToolResult setPayment(ToolContext ctx, Map<String, Object> args) {
        String method = ToolArgs.string(args, "method");
        PaymentMethod parsed;
        try {
            parsed = PaymentMethod.valueOf(method == null ? "" : method.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return ToolResult.failure("Forma de pagamento inválida: " + method + ". Use PIX, CARD_LINK ou PAY_ON_DELIVERY.");
        }
        Cart cart = ordering.setPayment(owner(ctx), new PaymentChoice(parsed, ToolArgs.bool(args, "cash"),
                ToolArgs.cents(args, "change_for")));
        if (cart.changeIsInsufficient()) {
            return ToolResult.failure("O valor para troco (" + Money.format(cart.payment().changeForCents())
                    + ") é menor que o total do pedido (" + Money.format(cart.totalCents())
                    + "). Confirme o valor com o cliente.");
        }
        return cartChanged("Forma de pagamento guardada.", cart);
    }

    private ToolResult viewCart(ToolContext ctx, Map<String, Object> args) {
        Cart cart = ordering.review(owner(ctx));
        String summary = OrderText.cartSummary(cart);
        if (!cart.isComplete()) {
            return ToolResult.ok(summary + "\n\nAinda falta: " + String.join(", ", cart.missing()) + ".");
        }
        return ToolResult.ok("""
                Pedido completo. Envie ao cliente exatamente o resumo abaixo (sem alterar valores) e pergunte se \
                pode confirmar o pedido (ele deve responder "sim"):

                """ + summary);
    }

    private ToolResult confirmOrder(ToolContext ctx, Map<String, Object> args) {
        RestaurantOrdering.PlacedOrder placed = ordering.confirm(ctx.conversationId(), ctx.latestUserText(),
                ctx.latestMessageAt());
        Order order = placed.order();
        StringBuilder text = new StringBuilder(placed.alreadyPlaced()
                ? "Este pedido já tinha sido registrado. "
                : "Pedido registrado. ")
                .append("Envie ao cliente exatamente a mensagem abaixo, sem alterar valores:\n\n")
                .append(OrderText.orderConfirmation(order));
        if (placed.alreadyPlaced()) {
            // a repeated "sim": same order, no new charge or staff warning (create_payment resends the payment)
            return ToolResult.ok(text.toString());
        }
        List<ConversationAction> actions = new ArrayList<>();
        actions.add(new ConversationAction.NotifyStaff(PaymentText.newOrderForStaff(order)));
        Optional<PaymentCharge> charge = payments.charge(order);
        if (order.feeStatus() == DeliveryFeeStatus.TO_CONFIRM && !order.paysOnline()) {
            text.append("\n\nO restaurante vai confirmar a taxa de entrega com você.");
        }
        text.append(PaymentText.afterConfirmation(order, charge.isPresent()));
        if (charge.isPresent()) {
            payments.instructions(order, charge.get())
                    .forEach(message -> actions.add(new ConversationAction.SendToCustomer(message)));
        } else if (order.paysOnline() && order.feeStatus() == DeliveryFeeStatus.KNOWN) {
            actions.add(new ConversationAction.NotifyStaff("⚠️ Não consegui gerar o pagamento online do pedido nº "
                    + order.number() + ". Envie os dados de pagamento ao cliente."));
        }
        return new ToolResult(text.toString(), false, actions);
    }

    private ToolResult createPayment(ToolContext ctx, Map<String, Object> args) {
        RestaurantPayments.Resent resent = payments.resend(ctx.conversationId());
        return switch (resent.outcome()) {
            case SENT -> {
                List<ConversationAction> actions = payments.instructions(resent.order(), resent.charge()).stream()
                        .<ConversationAction>map(ConversationAction.SendToCustomer::new).toList();
                yield new ToolResult("Os dados de pagamento do pedido nº " + resent.order().number()
                        + " serão enviados logo depois da sua resposta. Diga ao cliente, em uma frase, que eles "
                        + "vêm a seguir; não repita valores nem códigos.", false, actions);
            }
            case NO_ORDER -> ToolResult.failure("Este cliente ainda não tem pedido confirmado.");
            case ALREADY_PAID -> ToolResult.ok("O pedido nº " + resent.order().number() + " já está pago.");
            case PAY_ON_DELIVERY -> ToolResult.ok("O pedido nº " + resent.order().number()
                    + " é pago na entrega; não há Pix nem link.");
            case FEE_TO_CONFIRM -> ToolResult.ok("A taxa de entrega do pedido nº " + resent.order().number()
                    + " ainda vai ser confirmada pelo restaurante, que envia os dados de pagamento em seguida.");
            case NOT_PAYABLE -> ToolResult.ok("O pedido nº " + resent.order().number()
                    + " não está mais aguardando pagamento (cancelado ou estornado).");
            case UNAVAILABLE -> new ToolResult("Não foi possível gerar o pagamento agora. Diga ao cliente que o "
                    + "restaurante vai enviar os dados para o pagamento.", false,
                    List.of(new ConversationAction.NotifyStaff("⚠️ Não consegui gerar o pagamento online do pedido "
                            + "nº " + resent.order().number() + ". Envie os dados de pagamento ao cliente.")));
        };
    }

    private ToolResult requestHuman(ToolContext ctx, Map<String, Object> args) {
        String reason = ToolArgs.string(args, "reason");
        return ToolResult.ok("""
                Uma pessoa da equipe foi avisada e o atendimento automático foi pausado nesta conversa. Diga ao \
                cliente, em uma frase, que alguém da equipe vai responder em breve.""",
                new ConversationAction.HandOffToHuman(reason == null || reason.isBlank()
                        ? "Cliente pediu atendimento humano." : reason));
    }

    // ---- helpers ----------------------------------------------------------------------------------------

    private static ToolResult cartChanged(String what, Cart cart) {
        String text = what + "\n\n" + OrderText.cartSummary(cart);
        return ToolResult.ok(cart.isComplete() ? text
                : text + "\n\nAinda falta: " + String.join(", ", cart.missing()) + ".");
    }

    private static CartUseCases.Owner owner(ToolContext ctx) {
        return new CartUseCases.Owner(ctx.conversationId(), ctx.customerPhone(), ctx.customerName());
    }

    private static Integer requiredLine(Map<String, Object> args) {
        Integer line = ToolArgs.integer(args, "line");
        if (line == null) {
            throw new CatalogValidationException("Informe o número do item no resumo do carrinho.");
        }
        return line;
    }
}
