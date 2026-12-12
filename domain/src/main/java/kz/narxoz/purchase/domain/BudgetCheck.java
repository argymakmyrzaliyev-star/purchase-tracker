package kz.narxoz.purchase.domain;

/** Required, non-reserving budget eligibility check. No HTTP types cross this port. */
public interface BudgetCheck {
    void check(PurchaseId purchaseId);
}
