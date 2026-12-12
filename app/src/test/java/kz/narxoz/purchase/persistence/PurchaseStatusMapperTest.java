package kz.narxoz.purchase.persistence;

import kz.narxoz.purchase.domain.PurchaseStatus;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PurchaseStatusMapperTest {
    @ParameterizedTest
    @ValueSource(strings = {"DRAFT", "APPROVED", "ORDERED"})
    void allProductStatusesRoundTrip(String code) {
        PurchaseStatus status = PurchaseStatus.parse(code);
        assertEquals(status, PurchaseStatusMapper.fromDatabase(PurchaseStatusMapper.toDatabase(status)));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"UNKNOWN", "OPEN", "draft", " DRAFT "})
    void unknownDatabaseTextIsRejected(String value) {
        assertThrows(IllegalStateException.class, () -> PurchaseStatusMapper.fromDatabase(value));
    }
}
