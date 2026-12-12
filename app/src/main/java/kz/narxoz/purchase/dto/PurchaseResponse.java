package kz.narxoz.purchase.dto;

import kz.narxoz.purchase.domain.PurchaseRequest;

import java.util.UUID;

public record PurchaseResponse(UUID id, String businessKey, String status, String title) {
    public static PurchaseResponse from(PurchaseRequest purchase) {
        return new PurchaseResponse(purchase.id().value(), purchase.businessKey().value(),
                purchase.status().code(), purchase.title());
    }
}
