package com.kenvia.capabilities.dataprovider.ordering;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kenvia.capabilities.core.domain.catalog.PaymentMethod;
import com.kenvia.capabilities.core.domain.ordering.Cart;
import com.kenvia.capabilities.core.domain.ordering.DeliveryAddress;
import com.kenvia.capabilities.core.domain.ordering.DeliveryFeeStatus;
import com.kenvia.capabilities.core.domain.ordering.Order;
import com.kenvia.capabilities.core.domain.ordering.OrderEvent;
import com.kenvia.capabilities.core.domain.ordering.OrderStatus;
import com.kenvia.capabilities.core.domain.ordering.PaymentChoice;
import com.kenvia.capabilities.core.domain.ordering.PaymentStatus;
import com.kenvia.capabilities.core.gateway.ordering.CartGateway;
import com.kenvia.capabilities.core.gateway.ordering.OrderGateway;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Carts and orders. Lines are stored as JSONB; money columns are integer cents. */
@Component
public class JdbcOrderingGateways implements CartGateway, OrderGateway {

    private final JdbcClient jdbc;
    private final CartItemsJson items;
    private final RowMapper<Cart> cartMapper;
    private final RowMapper<Order> orderMapper;

    public JdbcOrderingGateways(JdbcClient jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.items = new CartItemsJson(json);
        this.cartMapper = (rs, i) -> new Cart(rs.getObject("conversation_id", UUID.class),
                rs.getObject("tenant_id", UUID.class), rs.getString("customer_phone"), rs.getString("customer_name"),
                items.read(rs.getString("items")), address(rs),
                DeliveryFeeStatus.valueOf(rs.getString("fee_status")), rs.getObject("delivery_fee_cents", Long.class),
                payment(rs), rs.getInt("version"), rs.getObject("reviewed_version", Integer.class),
                instant(rs, "reviewed_at"),
                instant(rs, "updated_at"));
        this.orderMapper = (rs, i) -> new Order(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class),
                rs.getInt("number"), rs.getObject("conversation_id", UUID.class), rs.getString("customer_phone"),
                rs.getString("customer_name"), items.read(rs.getString("items")), address(rs),
                DeliveryFeeStatus.valueOf(rs.getString("fee_status")), rs.getLong("subtotal_cents"),
                rs.getObject("delivery_fee_cents", Long.class), rs.getLong("total_cents"), payment(rs),
                OrderStatus.valueOf(rs.getString("status")), PaymentStatus.valueOf(rs.getString("payment_status")),
                instant(rs, "created_at"));
    }

    // ---- carts ------------------------------------------------------------------------------------------

    @Override
    public Optional<Cart> findCart(UUID conversationId) {
        return jdbc.sql("select * from carts where conversation_id = :id")
                .param("id", conversationId).query(cartMapper).optional();
    }

    @Override
    public void saveCart(Cart cart) {
        jdbc.sql("""
                        insert into carts (conversation_id, tenant_id, customer_phone, customer_name, items,
                                           address_street, address_district, address_reference, fee_status,
                                           delivery_fee_cents, payment_method, payment_cash, change_for_cents,
                                           version, reviewed_version, reviewed_at, updated_at)
                        values (:conversationId, :tenantId, :phone, :name, cast(:items as jsonb), :street, :district,
                                :reference, :feeStatus, :fee, :paymentMethod, :cash, :changeFor, :version, :reviewed,
                                :reviewedAt,
                                :updatedAt)
                        on conflict (conversation_id) do update
                           set customer_name = excluded.customer_name, items = excluded.items,
                               address_street = excluded.address_street, address_district = excluded.address_district,
                               address_reference = excluded.address_reference, fee_status = excluded.fee_status,
                               delivery_fee_cents = excluded.delivery_fee_cents,
                               payment_method = excluded.payment_method, payment_cash = excluded.payment_cash,
                               change_for_cents = excluded.change_for_cents, version = excluded.version,
                               reviewed_version = excluded.reviewed_version, reviewed_at = excluded.reviewed_at,
                               updated_at = excluded.updated_at""")
                .param("conversationId", cart.conversationId())
                .param("tenantId", cart.tenantId())
                .param("phone", cart.customerPhone())
                .param("name", cart.customerName())
                .param("items", items.write(cart.items()))
                .param("street", cart.address() == null ? null : cart.address().street())
                .param("district", cart.address() == null ? null : cart.address().neighborhood())
                .param("reference", cart.address() == null ? null : cart.address().reference())
                .param("feeStatus", cart.feeStatus().name())
                .param("fee", cart.deliveryFeeCents())
                .param("paymentMethod", cart.payment() == null ? null : cart.payment().method().name())
                .param("cash", cart.payment() != null && cart.payment().cash())
                .param("changeFor", cart.payment() == null ? null : cart.payment().changeForCents())
                .param("version", cart.version())
                .param("reviewed", cart.reviewedVersion())
                .param("reviewedAt", ts(cart.reviewedAt()))
                .param("updatedAt", ts(cart.updatedAt()))
                .update();
    }

    @Override
    public void deleteCart(UUID conversationId) {
        jdbc.sql("delete from carts where conversation_id = :id").param("id", conversationId).update();
    }

    // ---- orders -----------------------------------------------------------------------------------------

    @Override
    public int nextNumber(UUID tenantId) {
        // transaction-scoped lock per tenant: concurrent confirmations wait instead of reusing a number
        jdbc.sql("select pg_advisory_xact_lock(hashtextextended('orders:' || cast(:tenantId as text), 0))")
                .param("tenantId", tenantId).query((rs, i) -> 1).list();
        return jdbc.sql("select coalesce(max(number), 0) + 1 from orders where tenant_id = :tenantId")
                .param("tenantId", tenantId).query(Integer.class).single();
    }

    @Override
    public void create(Order order) {
        jdbc.sql("""
                        insert into orders (id, tenant_id, number, conversation_id, customer_phone, customer_name, items,
                                            address_street, address_district, address_reference, fee_status,
                                            subtotal_cents, delivery_fee_cents, total_cents, payment_method,
                                            payment_cash, change_for_cents, status, payment_status, created_at,
                                            updated_at)
                        values (:id, :tenantId, :number, :conversationId, :phone, :name, cast(:items as jsonb), :street,
                                :district, :reference, :feeStatus, :subtotal, :fee, :total, :paymentMethod, :cash,
                                :changeFor, :status, :paymentStatus, :createdAt, :createdAt)""")
                .param("id", order.id())
                .param("tenantId", order.tenantId())
                .param("number", order.number())
                .param("conversationId", order.conversationId())
                .param("phone", order.customerPhone())
                .param("name", order.customerName())
                .param("items", items.write(order.items()))
                .param("street", order.address().street())
                .param("district", order.address().neighborhood())
                .param("reference", order.address().reference())
                .param("feeStatus", order.feeStatus().name())
                .param("subtotal", order.subtotalCents())
                .param("fee", order.deliveryFeeCents())
                .param("total", order.totalCents())
                .param("paymentMethod", order.payment().method().name())
                .param("cash", order.payment().cash())
                .param("changeFor", order.payment().changeForCents())
                .param("status", order.status().name())
                .param("paymentStatus", order.paymentStatus().name())
                .param("createdAt", ts(order.createdAt()))
                .update();
    }

    @Override
    public Optional<Order> findLatestByConversation(UUID conversationId) {
        return jdbc.sql("select * from orders where conversation_id = :id order by created_at desc limit 1")
                .param("id", conversationId).query(orderMapper).optional();
    }

    @Override
    public List<Order> listCreatedBetween(UUID tenantId, Instant from, Instant to) {
        return jdbc.sql("""
                        select * from orders
                         where tenant_id = :tenantId and created_at >= :from and created_at < :to
                         order by created_at, number""")
                .param("tenantId", tenantId).param("from", ts(from)).param("to", ts(to))
                .query(orderMapper).list();
    }

    @Override
    public Optional<Order> findById(UUID orderId) {
        return jdbc.sql("select * from orders where id = :id").param("id", orderId).query(orderMapper).optional();
    }

    @Override
    public boolean updateStatus(UUID orderId, OrderStatus from, OrderStatus to, Instant at) {
        return jdbc.sql("update orders set status = :to, updated_at = :at where id = :id and status = :from")
                .param("to", to.name()).param("at", ts(at)).param("id", orderId).param("from", from.name())
                .update() == 1;
    }

    @Override
    public boolean updatePaymentStatus(UUID orderId, PaymentStatus from, PaymentStatus to, Instant at) {
        return jdbc.sql("""
                        update orders set payment_status = :to, updated_at = :at
                         where id = :id and payment_status = :from""")
                .param("to", to.name()).param("at", ts(at)).param("id", orderId).param("from", from.name())
                .update() == 1;
    }

    @Override
    public void addEvent(OrderEvent event) {
        jdbc.sql("""
                        insert into order_events (id, tenant_id, order_id, kind, from_value, to_value, actor, created_at)
                        values (:id, :tenantId, :orderId, :kind, :from, :to, :actor, :at)""")
                .param("id", event.id()).param("tenantId", event.tenantId()).param("orderId", event.orderId())
                .param("kind", event.kind().name()).param("from", event.from()).param("to", event.to())
                .param("actor", event.actor()).param("at", ts(event.createdAt()))
                .update();
    }

    @Override
    public List<OrderEvent> events(UUID orderId) {
        return jdbc.sql("select * from order_events where order_id = :id order by created_at, kind desc")
                .param("id", orderId)
                .query((rs, i) -> new OrderEvent(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class),
                        rs.getObject("order_id", UUID.class), OrderEvent.Kind.valueOf(rs.getString("kind")),
                        rs.getString("from_value"), rs.getString("to_value"), rs.getString("actor"),
                        instant(rs, "created_at")))
                .list();
    }

    // ---- mapping ----------------------------------------------------------------------------------------

    private static DeliveryAddress address(ResultSet rs) throws SQLException {
        String street = rs.getString("address_street");
        return street == null ? null
                : new DeliveryAddress(street, rs.getString("address_district"), rs.getString("address_reference"));
    }

    private static PaymentChoice payment(ResultSet rs) throws SQLException {
        String method = rs.getString("payment_method");
        return method == null ? null : new PaymentChoice(PaymentMethod.valueOf(method), rs.getBoolean("payment_cash"),
                rs.getObject("change_for_cents", Long.class));
    }

    private static OffsetDateTime ts(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
