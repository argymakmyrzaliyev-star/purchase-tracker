package kz.narxoz.purchase.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceException;
import kz.narxoz.purchase.domain.*;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

import java.sql.SQLException;
import java.util.Optional;

@Repository
@Transactional(readOnly = true)
public class PurchaseJpa implements PurchaseRepository {
    private final EntityManager db;

    public PurchaseJpa(EntityManager db) {
        this.db = db;
    }

    @Override
    @Transactional
    public void insert(PurchaseRequest purchase) {
        try {
            db.persist(new PurchaseEntity(purchase));
            // Force the constraint check before leaving this adapter.
            db.flush();
        } catch (PersistenceException error) {
            for (Throwable cause = error; cause != null; cause = cause.getCause()) {
                if (cause instanceof SQLException sql && "23505".equals(sql.getSQLState())) {
                    throw new DuplicatePurchase(purchase.businessKey(), error);
                }
            }
            throw error;
        }
    }

    @Override
    public long count(PurchaseKey key) {
        return db.createQuery("select count(p) from PurchaseEntity p where p.businessKey = :key", Long.class)
                .setParameter("key", key.value()).getSingleResult();
    }

    @Override
    public Optional<PurchaseRequest> find(PurchaseKey key) {
        return db.createQuery("select p from PurchaseEntity p where p.businessKey = :key", PurchaseEntity.class)
                .setParameter("key", key.value()).getResultList().stream().findFirst().map(PurchaseEntity::toDomain);
    }

    @Override
    public Optional<PurchaseRequest> findById(PurchaseId id) {
        return Optional.ofNullable(db.find(PurchaseEntity.class, id.value())).map(PurchaseEntity::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<PurchaseRequest> findByIdForUpdate(PurchaseId id) {
        return Optional.ofNullable(db.find(PurchaseEntity.class, id.value(), LockModeType.PESSIMISTIC_WRITE))
                .map(PurchaseEntity::toDomain);
    }

    @Override
    @Transactional
    public boolean updateStatus(PurchaseId id, PurchaseStatus expected, PurchaseStatus next) {
        int changed = db.createQuery("""
                update PurchaseEntity p set p.status = :next
                where p.id = :id and p.status = :expected
                """).setParameter("id", id.value())
                .setParameter("expected", expected.code())
                .setParameter("next", next.code()).executeUpdate();
        // Bulk JPQL does not update the managed instance loaded by the row lock.
        db.clear();
        return changed == 1;
    }
}
