package com.example

import com.example.data.local.StockReturnEntity
import com.example.data.local.StockReturnStatus
import com.example.data.local.VendorEntity
import com.example.data.local.VendorLedgerMath
import com.example.data.local.VendorTransactionEntity
import com.example.data.local.VendorTransactionType
import org.junit.Assert.assertEquals
import org.junit.Test

class VendorLedgerMathTest {

    @Test
    fun calculateStockReturn_computesExactDeductionAndCargo() {
        // 50 bags @ Rs. 1,000 = Rs. 50,000 gross; 5% cut = Rs. 2,500; cargo = Rs. 1,500 => net Rs. 46,000
        val calc = VendorLedgerMath.calculateStockReturn(
            quantity = 50,
            unitRate = 1000.0,
            deductionPercent = 5.0,
            cargoCharges = 1500.0
        )
        assertEquals(50000.0, calc.grossAmount, 0.001)
        assertEquals(5.0, calc.deductionPercent, 0.001)
        assertEquals(2500.0, calc.deductionAmount, 0.001)
        assertEquals(1500.0, calc.cargoCharges, 0.001)
        assertEquals(46000.0, calc.netRefundAmount, 0.001)
    }

    @Test
    fun calculateStockReturn_clampsExcessDeductionAndCargoAtZero() {
        val calc = VendorLedgerMath.calculateStockReturn(
            quantity = 10,
            unitRate = 100.0,
            deductionPercent = 120.0,
            cargoCharges = 500.0
        )
        assertEquals(1000.0, calc.grossAmount, 0.001)
        assertEquals(100.0, calc.deductionPercent, 0.001)
        assertEquals(1000.0, calc.deductionAmount, 0.001)
        assertEquals(0.0, calc.netRefundAmount, 0.001)
    }

    @Test
    fun computeVendorBalance_handlesOpeningAdvancePurchasesCreditsDirectRefundsAndDeletesWithoutDuplication() {
        val vendor = VendorEntity(
            id = "v-1",
            businessId = "b-1",
            name = "Engro Dealer",
            openingBalance = 100000.0 // Rs. 100,000 opening advance
        )

        val txs = listOf(
            // Additional advance paid (+50,000) -> 150,000
            VendorTransactionEntity(
                id = "t-1",
                businessId = "b-1",
                vendorId = "v-1",
                vendorName = "Engro Dealer",
                type = VendorTransactionType.VENDOR_PAYMENT.name,
                amount = 50000.0,
                signedAmount = 50000.0
            ),
            // Stock purchase deducted from vendor balance (-120,000) -> 30,000
            VendorTransactionEntity(
                id = "t-2",
                businessId = "b-1",
                vendorId = "v-1",
                vendorName = "Engro Dealer",
                type = VendorTransactionType.STOCK_PURCHASE.name,
                amount = 120000.0,
                signedAmount = -120000.0
            ),
            // Approved return credited to vendor balance (+46,000) -> 76,000
            VendorTransactionEntity(
                id = "t-3",
                businessId = "b-1",
                vendorId = "v-1",
                vendorName = "Engro Dealer",
                type = VendorTransactionType.STOCK_RETURN_CREDIT.name,
                amount = 46000.0,
                signedAmount = 46000.0
            ),
            // Approved return settled via direct cash refund (signedAmount = 0.0) -> still 76,000
            VendorTransactionEntity(
                id = "t-4",
                businessId = "b-1",
                vendorId = "v-1",
                vendorName = "Engro Dealer",
                type = VendorTransactionType.STOCK_RETURN_REFUND.name,
                amount = 12000.0,
                signedAmount = 0.0
            ),
            // Deleted transaction should be ignored
            VendorTransactionEntity(
                id = "t-5",
                businessId = "b-1",
                vendorId = "v-1",
                vendorName = "Engro Dealer",
                type = VendorTransactionType.VENDOR_PAYMENT.name,
                amount = 99999.0,
                signedAmount = 99999.0,
                isDeleted = true
            ),
            // Another vendor's transaction should be ignored
            VendorTransactionEntity(
                id = "t-6",
                businessId = "b-1",
                vendorId = "v-other",
                vendorName = "Other",
                type = VendorTransactionType.VENDOR_PAYMENT.name,
                amount = 88888.0,
                signedAmount = 88888.0
            )
        )

        val liveBalance = VendorLedgerMath.computeVendorBalance(vendor, txs)
        assertEquals(76000.0, liveBalance, 0.001)
    }

    @Test
    fun computeVendorPendingReturns_onlySumsActivePendingReturnsForVendor() {
        val returns = listOf(
            StockReturnEntity(
                id = "r-1",
                businessId = "b-1",
                productId = "p-1",
                productName = "DAP Bag",
                vendorId = "v-1",
                vendorName = "Engro Dealer",
                quantity = 20,
                unitRate = 1000.0,
                grossAmount = 20000.0,
                netRefundAmount = 19000.0,
                status = StockReturnStatus.PENDING.name
            ),
            StockReturnEntity(
                id = "r-2",
                businessId = "b-1",
                productId = "p-2",
                productName = "Urea Bag",
                vendorId = "v-1",
                vendorName = "Engro Dealer",
                quantity = 10,
                unitRate = 500.0,
                grossAmount = 5000.0,
                netRefundAmount = 4500.0,
                status = StockReturnStatus.APPROVED.name
            ),
            StockReturnEntity(
                id = "r-3",
                businessId = "b-1",
                productId = "p-3",
                productName = "Seed Pack",
                vendorId = "v-1",
                vendorName = "Engro Dealer",
                quantity = 5,
                unitRate = 200.0,
                grossAmount = 1000.0,
                netRefundAmount = 900.0,
                status = StockReturnStatus.REJECTED.name
            ),
            StockReturnEntity(
                id = "r-4",
                businessId = "b-1",
                productId = "p-4",
                productName = "Deleted Pending",
                vendorId = "v-1",
                vendorName = "Engro Dealer",
                quantity = 5,
                unitRate = 200.0,
                grossAmount = 1000.0,
                netRefundAmount = 1000.0,
                status = StockReturnStatus.PENDING.name,
                isDeleted = true
            )
        )

        val pendingTotal = VendorLedgerMath.computeVendorPendingReturns("v-1", returns)
        assertEquals(19000.0, pendingTotal, 0.001)
    }
}
