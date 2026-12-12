package kz.narxoz.purchase.domain;

/** Enforces the purchase status table. */
public final class TransitionRule implements Rule {
    @Override
    public void check(PurchaseStatus from, PurchaseStatus to) {
        boolean allowed = switch (from) {
            case PurchaseStatus.Draft draft -> to instanceof PurchaseStatus.Approved;
            case PurchaseStatus.Approved approved -> to instanceof PurchaseStatus.Ordered;
            case PurchaseStatus.Ordered ordered -> false;
        };

        if (!allowed) {
            throw new InvalidTransition("Cannot move purchase from " + from.code() + " to " + to.code());
        }
    }
}
