package kz.narxoz.purchase.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import kz.narxoz.purchase.domain.PurchaseId;
import kz.narxoz.purchase.domain.PurchaseKey;
import kz.narxoz.purchase.domain.PurchaseRequest;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "purchase_request")
public class PurchaseEntity {
    @Id
    private UUID id;

    @Column(name = "business_key", nullable = false, unique = true, columnDefinition = "text")
    private String businessKey;

    @Column(nullable = false, columnDefinition = "text")
    private String status;

    @Column(nullable = false, columnDefinition = "text")
    private String title;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    protected PurchaseEntity() {}

    PurchaseEntity(PurchaseRequest purchase) {
        id = purchase.id().value();
        businessKey = purchase.businessKey().value();
        status = PurchaseStatusMapper.toDatabase(purchase.status());
        title = purchase.title();
    }

    PurchaseRequest toDomain() {
        return new PurchaseRequest(new PurchaseId(id), new PurchaseKey(businessKey),
                PurchaseStatusMapper.fromDatabase(status), title);
    }
}
