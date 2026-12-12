package kz.narxoz.purchase.domain;

/** The sealed variants model the lifecycle. Codes remain stable for SQL and JSON. */
public sealed interface PurchaseStatus
        permits PurchaseStatus.Draft, PurchaseStatus.Approved, PurchaseStatus.Ordered {
    record Draft() implements PurchaseStatus {}
    record Approved() implements PurchaseStatus {}
    record Ordered() implements PurchaseStatus {}

    PurchaseStatus DRAFT = new Draft();
    PurchaseStatus APPROVED = new Approved();
    PurchaseStatus ORDERED = new Ordered();

    default String code() {
        return switch (this) {
            case Draft draft -> "DRAFT";
            case Approved approved -> "APPROVED";
            case Ordered ordered -> "ORDERED";
        };
    }

    static PurchaseStatus parse(String code) {
        return switch (code) {
            case "DRAFT" -> DRAFT;
            case "APPROVED" -> APPROVED;
            case "ORDERED" -> ORDERED;
            case null, default -> throw new IllegalArgumentException("Unknown purchase status");
        };
    }
}
