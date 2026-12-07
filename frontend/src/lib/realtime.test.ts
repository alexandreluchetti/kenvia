import { invalidationsFor } from "./realtime";

describe("panel pushes", () => {
  it("reload the conversation of a new message", () => {
    expect(invalidationsFor({ type: "MESSAGE", conversationId: "c1", messageId: "m1", name: null }))
      .toEqual([["conversations"], ["messages", "c1"]]);
  });

  it("reload the orders on order and payment events only", () => {
    expect(invalidationsFor({ type: "DOMAIN_EVENT", conversationId: null, messageId: null, name: "OrderPlaced" }))
      .toEqual([["orders"], ["order"]]);
    expect(invalidationsFor({ type: "DOMAIN_EVENT", conversationId: null, messageId: null, name: "PaymentStatusChanged" }))
      .toEqual([["orders"], ["order"]]);
    expect(invalidationsFor({ type: "DOMAIN_EVENT", conversationId: null, messageId: null, name: "SomethingElse" }))
      .toEqual([]);
  });
});
