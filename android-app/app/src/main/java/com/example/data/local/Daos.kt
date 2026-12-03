package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class MonthlyTotalRow(
    val yearMonth: String,
    val total: Double
)

@Dao
interface BusinessDao {
    @Query("SELECT * FROM businesses WHERE isDeleted = 0 ORDER BY createdAt ASC")
    fun observeBusinesses(): Flow<List<BusinessEntity>>

    @Query("SELECT * FROM businesses WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): BusinessEntity?

    @Query("SELECT COUNT(*) FROM businesses WHERE isDeleted = 0")
    suspend fun countActiveBusinesses(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(business: BusinessEntity)

    @Query("UPDATE businesses SET isDeleted = 1, updatedAt = :timestamp, syncStatus = 'PENDING' WHERE id = :id")
    suspend fun softDelete(id: String, timestamp: Long = System.currentTimeMillis())

    @Query("SELECT * FROM businesses WHERE syncStatus = 'PENDING'")
    suspend fun getPendingSync(): List<BusinessEntity>

    @Query("UPDATE businesses SET syncStatus = 'SYNCED' WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<String>)

    @Query("SELECT COUNT(*) FROM businesses WHERE syncStatus = 'PENDING'")
    fun observePendingCount(): Flow<Int>

    @Query("DELETE FROM businesses")
    suspend fun deleteAll()
}

@Dao
interface CustomerDao {
    @Query("SELECT * FROM customers WHERE businessId = :businessId AND isDeleted = 0 ORDER BY name ASC")
    fun observeByBusiness(businessId: String): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM customers WHERE isDeleted = 0 ORDER BY name ASC")
    fun observeAllActive(): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM customers WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CustomerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(customer: CustomerEntity)

    @Query(
        "UPDATE customers SET isDeleted = 1, " +
            "performedById = CASE WHEN :performedById != '' THEN :performedById ELSE performedById END, " +
            "performedByName = CASE WHEN :performedByName != '' THEN :performedByName ELSE performedByName END, " +
            "updatedAt = :timestamp, syncStatus = 'PENDING' WHERE id = :id"
    )
    suspend fun softDelete(
        id: String,
        timestamp: Long = System.currentTimeMillis(),
        performedById: String = "",
        performedByName: String = ""
    )

    @Query(
        "UPDATE customers SET isDeleted = 1, " +
            "performedById = CASE WHEN :performedById != '' THEN :performedById ELSE performedById END, " +
            "performedByName = CASE WHEN :performedByName != '' THEN :performedByName ELSE performedByName END, " +
            "updatedAt = :timestamp, syncStatus = :syncStatus WHERE businessId = :businessId AND isDeleted = 0"
    )
    suspend fun softDeleteByBusiness(
        businessId: String,
        timestamp: Long = System.currentTimeMillis(),
        performedById: String = "",
        performedByName: String = "",
        syncStatus: String = SyncStatus.PENDING.name
    ): Int

    @Query("SELECT * FROM customers WHERE syncStatus = 'PENDING'")
    suspend fun getPendingSync(): List<CustomerEntity>

    @Query("UPDATE customers SET syncStatus = 'SYNCED' WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<String>)

    @Query("SELECT COUNT(*) FROM customers WHERE syncStatus = 'PENDING'")
    fun observePendingCount(): Flow<Int>

    @Query("DELETE FROM customers")
    suspend fun deleteAll()
}

@Dao
interface ProductDao {
    @Query("SELECT * FROM products WHERE businessId = :businessId AND isDeleted = 0 ORDER BY name ASC")
    fun observeByBusiness(businessId: String): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE isDeleted = 0 ORDER BY name ASC")
    fun observeAllActive(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE businessId = :businessId AND barcode = :barcode AND isDeleted = 0 LIMIT 1")
    suspend fun findByBarcode(businessId: String, barcode: String): ProductEntity?

    @Query("SELECT * FROM products WHERE businessId = :businessId AND isDeleted = 0 ORDER BY name ASC")
    suspend fun getActiveByBusiness(businessId: String): List<ProductEntity>

    @Query("SELECT * FROM products WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ProductEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(product: ProductEntity)

    @Query(
        "UPDATE products SET stockQty = stockQty + :delta, performedById = CASE WHEN :performedById != '' THEN :performedById ELSE performedById END, " +
            "performedByName = CASE WHEN :performedByName != '' THEN :performedByName ELSE performedByName END, " +
            "updatedAt = :timestamp, syncStatus = 'PENDING' WHERE id = :id"
    )
    suspend fun adjustStock(
        id: String,
        delta: Int,
        timestamp: Long = System.currentTimeMillis(),
        performedById: String = "",
        performedByName: String = ""
    )

    @Query(
        "UPDATE products SET isDeleted = 1, " +
            "performedById = CASE WHEN :performedById != '' THEN :performedById ELSE performedById END, " +
            "performedByName = CASE WHEN :performedByName != '' THEN :performedByName ELSE performedByName END, " +
            "updatedAt = :timestamp, syncStatus = 'PENDING' WHERE id = :id"
    )
    suspend fun softDelete(
        id: String,
        timestamp: Long = System.currentTimeMillis(),
        performedById: String = "",
        performedByName: String = ""
    )

    @Query(
        "UPDATE products SET isDeleted = 1, " +
            "performedById = CASE WHEN :performedById != '' THEN :performedById ELSE performedById END, " +
            "performedByName = CASE WHEN :performedByName != '' THEN :performedByName ELSE performedByName END, " +
            "updatedAt = :timestamp, syncStatus = :syncStatus WHERE businessId = :businessId AND isDeleted = 0"
    )
    suspend fun softDeleteByBusiness(
        businessId: String,
        timestamp: Long = System.currentTimeMillis(),
        performedById: String = "",
        performedByName: String = "",
        syncStatus: String = SyncStatus.PENDING.name
    ): Int

    // Vendor delete with the "vendor & products" scope: soft-deletes every
    // active product linked to the vendor, with the same actor tracking and
    // pending-sync marking as a single product delete.
    @Query(
        "UPDATE products SET isDeleted = 1, " +
            "performedById = CASE WHEN :performedById != '' THEN :performedById ELSE performedById END, " +
            "performedByName = CASE WHEN :performedByName != '' THEN :performedByName ELSE performedByName END, " +
            "updatedAt = :timestamp, syncStatus = 'PENDING' WHERE vendorId = :vendorId AND isDeleted = 0"
    )
    suspend fun softDeleteByVendor(
        vendorId: String,
        timestamp: Long = System.currentTimeMillis(),
        performedById: String = "",
        performedByName: String = ""
    ): Int

    @Query("SELECT * FROM products WHERE syncStatus = 'PENDING'")
    suspend fun getPendingSync(): List<ProductEntity>

    @Query("UPDATE products SET syncStatus = 'SYNCED' WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<String>)

    @Query("SELECT COUNT(*) FROM products WHERE syncStatus = 'PENDING'")
    fun observePendingCount(): Flow<Int>

    @Query("DELETE FROM products")
    suspend fun deleteAll()
}

@Dao
interface InvoiceDao {
    @Transaction
    @Query("SELECT * FROM invoices WHERE businessId = :businessId AND isDeleted = 0 ORDER BY createdAt DESC")
    fun observeByBusiness(businessId: String): Flow<List<InvoiceWithItems>>

    @Transaction
    @Query("SELECT * FROM invoices WHERE isDeleted = 0 ORDER BY createdAt DESC")
    fun observeAllActive(): Flow<List<InvoiceWithItems>>

    @Query(
        "SELECT strftime('%Y-%m', createdAt / 1000, 'unixepoch', 'localtime') AS yearMonth, " +
            "COALESCE(SUM(grandTotal), 0.0) AS total " +
            "FROM invoices " +
            "WHERE businessId = :businessId AND isDeleted = 0 AND isReturned = 0 AND createdAt >= :sinceMillis " +
            "GROUP BY yearMonth ORDER BY yearMonth ASC"
    )
    fun observeMonthlySalesTotals(businessId: String, sinceMillis: Long): Flow<List<MonthlyTotalRow>>

    @Query(
        "SELECT strftime('%Y-%m', createdAt / 1000, 'unixepoch', 'localtime') AS yearMonth, " +
            "COALESCE(SUM(grandTotal), 0.0) AS total " +
            "FROM invoices " +
            "WHERE isDeleted = 0 AND isReturned = 0 AND createdAt >= :sinceMillis " +
            "GROUP BY yearMonth ORDER BY yearMonth ASC"
    )
    fun observeAllMonthlySalesTotals(sinceMillis: Long): Flow<List<MonthlyTotalRow>>

    @Query(
        "SELECT strftime('%Y-%m', createdAt / 1000, 'unixepoch', 'localtime') AS yearMonth, " +
            "COALESCE(SUM(grandTotal), 0.0) AS total " +
            "FROM invoices " +
            "WHERE businessId IN (:businessIds) AND isDeleted = 0 AND isReturned = 0 AND createdAt >= :sinceMillis " +
            "GROUP BY yearMonth ORDER BY yearMonth ASC"
    )
    fun observeMonthlySalesTotalsForBusinesses(businessIds: List<String>, sinceMillis: Long): Flow<List<MonthlyTotalRow>>

    @Transaction
    @Query("SELECT * FROM invoices WHERE id = :id LIMIT 1")
    suspend fun getWithItems(id: String): InvoiceWithItems?

    @Query("SELECT COUNT(*) FROM invoices WHERE businessId = :businessId")
    suspend fun countForBusiness(businessId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInvoice(invoice: InvoiceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItems(items: List<InvoiceItemEntity>)

    @Query("DELETE FROM invoice_items WHERE invoiceId = :invoiceId")
    suspend fun deleteItemsForInvoice(invoiceId: String)

    @Transaction
    suspend fun upsertInvoiceWithItems(invoice: InvoiceEntity, items: List<InvoiceItemEntity>) {
        upsertInvoice(invoice)
        deleteItemsForInvoice(invoice.id)
        if (items.isNotEmpty()) {
            upsertItems(items)
        }
    }

    @Query(
        "UPDATE invoices SET isDeleted = 1, " +
            "performedById = CASE WHEN :performedById != '' THEN :performedById ELSE performedById END, " +
            "performedByName = CASE WHEN :performedByName != '' THEN :performedByName ELSE performedByName END, " +
            "updatedAt = :timestamp, syncStatus = :syncStatus WHERE businessId = :businessId AND isDeleted = 0"
    )
    suspend fun softDeleteByBusiness(
        businessId: String,
        timestamp: Long = System.currentTimeMillis(),
        performedById: String = "",
        performedByName: String = "",
        syncStatus: String = SyncStatus.PENDING.name
    ): Int

    @Transaction
    @Query("SELECT * FROM invoices WHERE syncStatus = 'PENDING'")
    suspend fun getPendingSync(): List<InvoiceWithItems>

    @Query("UPDATE invoices SET syncStatus = 'SYNCED' WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<String>)

    @Query("SELECT COUNT(*) FROM invoices WHERE syncStatus = 'PENDING'")
    fun observePendingCount(): Flow<Int>

    @Query("DELETE FROM invoice_items")
    suspend fun deleteAllItems()

    @Query("DELETE FROM invoices")
    suspend fun deleteAll()
}

@Dao
interface ExpenseDao {
    @Query("SELECT * FROM expenses WHERE businessId = :businessId AND isDeleted = 0 ORDER BY expenseDateMillis DESC")
    fun observeByBusiness(businessId: String): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses WHERE isDeleted = 0 ORDER BY expenseDateMillis DESC")
    fun observeAllActive(): Flow<List<ExpenseEntity>>

    @Query(
        "SELECT strftime('%Y-%m', expenseDateMillis / 1000, 'unixepoch', 'localtime') AS yearMonth, " +
            "COALESCE(SUM(amount), 0.0) AS total " +
            "FROM expenses " +
            "WHERE businessId = :businessId AND isDeleted = 0 AND expenseDateMillis >= :sinceMillis " +
            "GROUP BY yearMonth ORDER BY yearMonth ASC"
    )
    fun observeMonthlyExpenseTotals(businessId: String, sinceMillis: Long): Flow<List<MonthlyTotalRow>>

    @Query(
        "SELECT strftime('%Y-%m', expenseDateMillis / 1000, 'unixepoch', 'localtime') AS yearMonth, " +
            "COALESCE(SUM(amount), 0.0) AS total " +
            "FROM expenses " +
            "WHERE isDeleted = 0 AND expenseDateMillis >= :sinceMillis " +
            "GROUP BY yearMonth ORDER BY yearMonth ASC"
    )
    fun observeAllMonthlyExpenseTotals(sinceMillis: Long): Flow<List<MonthlyTotalRow>>

    @Query(
        "SELECT strftime('%Y-%m', expenseDateMillis / 1000, 'unixepoch', 'localtime') AS yearMonth, " +
            "COALESCE(SUM(amount), 0.0) AS total " +
            "FROM expenses " +
            "WHERE businessId IN (:businessIds) AND isDeleted = 0 AND expenseDateMillis >= :sinceMillis " +
            "GROUP BY yearMonth ORDER BY yearMonth ASC"
    )
    fun observeMonthlyExpenseTotalsForBusinesses(businessIds: List<String>, sinceMillis: Long): Flow<List<MonthlyTotalRow>>

    @Query("SELECT * FROM expenses WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ExpenseEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(expense: ExpenseEntity)

    @Query(
        "UPDATE expenses SET isDeleted = 1, " +
            "performedById = CASE WHEN :performedById != '' THEN :performedById ELSE performedById END, " +
            "performedByName = CASE WHEN :performedByName != '' THEN :performedByName ELSE performedByName END, " +
            "updatedAt = :timestamp, syncStatus = 'PENDING' WHERE id = :id"
    )
    suspend fun softDelete(
        id: String,
        timestamp: Long = System.currentTimeMillis(),
        performedById: String = "",
        performedByName: String = ""
    )

    @Query(
        "UPDATE expenses SET isDeleted = 1, " +
            "performedById = CASE WHEN :performedById != '' THEN :performedById ELSE performedById END, " +
            "performedByName = CASE WHEN :performedByName != '' THEN :performedByName ELSE performedByName END, " +
            "updatedAt = :timestamp, syncStatus = :syncStatus WHERE businessId = :businessId AND isDeleted = 0"
    )
    suspend fun softDeleteByBusiness(
        businessId: String,
        timestamp: Long = System.currentTimeMillis(),
        performedById: String = "",
        performedByName: String = "",
        syncStatus: String = SyncStatus.PENDING.name
    ): Int

    @Query("SELECT * FROM expenses WHERE syncStatus = 'PENDING'")
    suspend fun getPendingSync(): List<ExpenseEntity>

    @Query("UPDATE expenses SET syncStatus = 'SYNCED' WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<String>)

    @Query("SELECT COUNT(*) FROM expenses WHERE syncStatus = 'PENDING'")
    fun observePendingCount(): Flow<Int>

    @Query("DELETE FROM expenses")
    suspend fun deleteAll()
}

@Dao
interface VendorDao {
    @Query("SELECT * FROM vendors WHERE businessId = :businessId AND isDeleted = 0 ORDER BY name ASC")
    fun observeByBusiness(businessId: String): Flow<List<VendorEntity>>

    @Query("SELECT * FROM vendors WHERE isDeleted = 0 ORDER BY name ASC")
    fun observeAllActive(): Flow<List<VendorEntity>>

    @Query("SELECT * FROM vendors WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): VendorEntity?

    @Query("SELECT * FROM vendors WHERE businessId = :businessId AND isDeleted = 0 ORDER BY name ASC")
    suspend fun getActiveByBusiness(businessId: String): List<VendorEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(vendor: VendorEntity)

    @Query(
        "UPDATE vendors SET isDeleted = 1, " +
            "performedById = CASE WHEN :performedById != '' THEN :performedById ELSE performedById END, " +
            "performedByName = CASE WHEN :performedByName != '' THEN :performedByName ELSE performedByName END, " +
            "updatedAt = :timestamp, syncStatus = 'PENDING' WHERE id = :id"
    )
    suspend fun softDelete(
        id: String,
        timestamp: Long = System.currentTimeMillis(),
        performedById: String = "",
        performedByName: String = ""
    )

    @Query(
        "UPDATE vendors SET isDeleted = 1, " +
            "performedById = CASE WHEN :performedById != '' THEN :performedById ELSE performedById END, " +
            "performedByName = CASE WHEN :performedByName != '' THEN :performedByName ELSE performedByName END, " +
            "updatedAt = :timestamp, syncStatus = :syncStatus WHERE businessId = :businessId AND isDeleted = 0"
    )
    suspend fun softDeleteByBusiness(
        businessId: String,
        timestamp: Long = System.currentTimeMillis(),
        performedById: String = "",
        performedByName: String = "",
        syncStatus: String = SyncStatus.PENDING.name
    ): Int

    @Query("SELECT * FROM vendors WHERE syncStatus = 'PENDING'")
    suspend fun getPendingSync(): List<VendorEntity>

    @Query("UPDATE vendors SET syncStatus = 'SYNCED' WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<String>)

    @Query("SELECT COUNT(*) FROM vendors WHERE syncStatus = 'PENDING'")
    fun observePendingCount(): Flow<Int>

    @Query("DELETE FROM vendors")
    suspend fun deleteAll()
}

@Dao
interface VendorTransactionDao {
    @Query("SELECT * FROM vendor_transactions WHERE businessId = :businessId AND isDeleted = 0 ORDER BY transactionDateMillis DESC, updatedAt DESC")
    fun observeByBusiness(businessId: String): Flow<List<VendorTransactionEntity>>

    @Query("SELECT * FROM vendor_transactions WHERE vendorId = :vendorId AND isDeleted = 0 ORDER BY transactionDateMillis DESC, updatedAt DESC")
    fun observeByVendor(vendorId: String): Flow<List<VendorTransactionEntity>>

    @Query("SELECT * FROM vendor_transactions WHERE isDeleted = 0 ORDER BY transactionDateMillis DESC")
    fun observeAllActive(): Flow<List<VendorTransactionEntity>>

    @Query("SELECT * FROM vendor_transactions WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): VendorTransactionEntity?

    @Query("SELECT * FROM vendor_transactions WHERE referenceId = :referenceId AND type = :type AND isDeleted = 0 LIMIT 1")
    suspend fun findByReferenceAndType(referenceId: String, type: String): VendorTransactionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(transaction: VendorTransactionEntity)

    @Query(
        "UPDATE vendor_transactions SET isDeleted = 1, " +
            "performedById = CASE WHEN :performedById != '' THEN :performedById ELSE performedById END, " +
            "performedByName = CASE WHEN :performedByName != '' THEN :performedByName ELSE performedByName END, " +
            "updatedAt = :timestamp, syncStatus = 'PENDING' WHERE id = :id"
    )
    suspend fun softDelete(
        id: String,
        timestamp: Long = System.currentTimeMillis(),
        performedById: String = "",
        performedByName: String = ""
    )

    @Query(
        "UPDATE vendor_transactions SET isDeleted = 1, " +
            "performedById = CASE WHEN :performedById != '' THEN :performedById ELSE performedById END, " +
            "performedByName = CASE WHEN :performedByName != '' THEN :performedByName ELSE performedByName END, " +
            "updatedAt = :timestamp, syncStatus = :syncStatus WHERE businessId = :businessId AND isDeleted = 0"
    )
    suspend fun softDeleteByBusiness(
        businessId: String,
        timestamp: Long = System.currentTimeMillis(),
        performedById: String = "",
        performedByName: String = "",
        syncStatus: String = SyncStatus.PENDING.name
    ): Int

    @Query("SELECT * FROM vendor_transactions WHERE syncStatus = 'PENDING'")
    suspend fun getPendingSync(): List<VendorTransactionEntity>

    @Query("UPDATE vendor_transactions SET syncStatus = 'SYNCED' WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<String>)

    @Query("SELECT COUNT(*) FROM vendor_transactions WHERE syncStatus = 'PENDING'")
    fun observePendingCount(): Flow<Int>

    @Query("DELETE FROM vendor_transactions")
    suspend fun deleteAll()
}

@Dao
interface StockReturnDao {
    @Query("SELECT * FROM stock_returns WHERE businessId = :businessId AND isDeleted = 0 ORDER BY createdAt DESC")
    fun observeByBusiness(businessId: String): Flow<List<StockReturnEntity>>

    @Query("SELECT * FROM stock_returns WHERE isDeleted = 0 ORDER BY createdAt DESC")
    fun observeAllActive(): Flow<List<StockReturnEntity>>

    @Query("SELECT * FROM stock_returns WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): StockReturnEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(stockReturn: StockReturnEntity)

    @Query(
        "UPDATE stock_returns SET isDeleted = 1, " +
            "performedById = CASE WHEN :performedById != '' THEN :performedById ELSE performedById END, " +
            "performedByName = CASE WHEN :performedByName != '' THEN :performedByName ELSE performedByName END, " +
            "updatedAt = :timestamp, syncStatus = 'PENDING' WHERE id = :id"
    )
    suspend fun softDelete(
        id: String,
        timestamp: Long = System.currentTimeMillis(),
        performedById: String = "",
        performedByName: String = ""
    )

    @Query(
        "UPDATE stock_returns SET isDeleted = 1, " +
            "performedById = CASE WHEN :performedById != '' THEN :performedById ELSE performedById END, " +
            "performedByName = CASE WHEN :performedByName != '' THEN :performedByName ELSE performedByName END, " +
            "updatedAt = :timestamp, syncStatus = :syncStatus WHERE businessId = :businessId AND isDeleted = 0"
    )
    suspend fun softDeleteByBusiness(
        businessId: String,
        timestamp: Long = System.currentTimeMillis(),
        performedById: String = "",
        performedByName: String = "",
        syncStatus: String = SyncStatus.PENDING.name
    ): Int

    @Query("SELECT * FROM stock_returns WHERE syncStatus = 'PENDING'")
    suspend fun getPendingSync(): List<StockReturnEntity>

    @Query("UPDATE stock_returns SET syncStatus = 'SYNCED' WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<String>)

    @Query("SELECT COUNT(*) FROM stock_returns WHERE syncStatus = 'PENDING'")
    fun observePendingCount(): Flow<Int>

    @Query("DELETE FROM stock_returns")
    suspend fun deleteAll()
}

@Dao
interface PurchaseImportDao {
    @Query("SELECT * FROM purchase_imports WHERE businessId = :businessId AND isDeleted = 0 ORDER BY createdAt DESC")
    fun observeByBusiness(businessId: String): Flow<List<PurchaseImportEntity>>

    @Query("SELECT * FROM purchase_imports WHERE isDeleted = 0 ORDER BY createdAt DESC")
    fun observeAllActive(): Flow<List<PurchaseImportEntity>>

    @Query("SELECT * FROM purchase_imports WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): PurchaseImportEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(purchaseImport: PurchaseImportEntity)

    @Query(
        "UPDATE purchase_imports SET isDeleted = 1, " +
            "performedById = CASE WHEN :performedById != '' THEN :performedById ELSE performedById END, " +
            "performedByName = CASE WHEN :performedByName != '' THEN :performedByName ELSE performedByName END, " +
            "updatedAt = :timestamp, syncStatus = 'PENDING' WHERE id = :id"
    )
    suspend fun softDelete(
        id: String,
        timestamp: Long = System.currentTimeMillis(),
        performedById: String = "",
        performedByName: String = ""
    )

    @Query(
        "UPDATE purchase_imports SET isDeleted = 1, " +
            "performedById = CASE WHEN :performedById != '' THEN :performedById ELSE performedById END, " +
            "performedByName = CASE WHEN :performedByName != '' THEN :performedByName ELSE performedByName END, " +
            "updatedAt = :timestamp, syncStatus = :syncStatus WHERE businessId = :businessId AND isDeleted = 0"
    )
    suspend fun softDeleteByBusiness(
        businessId: String,
        timestamp: Long = System.currentTimeMillis(),
        performedById: String = "",
        performedByName: String = "",
        syncStatus: String = SyncStatus.PENDING.name
    ): Int

    @Query("SELECT * FROM purchase_imports WHERE syncStatus = 'PENDING'")
    suspend fun getPendingSync(): List<PurchaseImportEntity>

    @Query("UPDATE purchase_imports SET syncStatus = 'SYNCED' WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<String>)

    @Query("SELECT COUNT(*) FROM purchase_imports WHERE syncStatus = 'PENDING'")
    fun observePendingCount(): Flow<Int>

    @Query("DELETE FROM purchase_imports")
    suspend fun deleteAll()
}

@Dao
interface PurchaseImportItemDao {
    @Query("SELECT * FROM purchase_import_items WHERE businessId = :businessId AND isDeleted = 0 ORDER BY createdAt ASC")
    fun observeByBusiness(businessId: String): Flow<List<PurchaseImportItemEntity>>

    @Query("SELECT * FROM purchase_import_items WHERE importId = :importId AND isDeleted = 0 ORDER BY createdAt ASC")
    fun observeByImport(importId: String): Flow<List<PurchaseImportItemEntity>>

    @Query("SELECT * FROM purchase_import_items WHERE isDeleted = 0 ORDER BY createdAt ASC")
    fun observeAllActive(): Flow<List<PurchaseImportItemEntity>>

    @Query("SELECT * FROM purchase_import_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): PurchaseImportItemEntity?

    @Query("SELECT * FROM purchase_import_items WHERE importId = :importId AND isDeleted = 0 ORDER BY createdAt ASC")
    suspend fun getByImport(importId: String): List<PurchaseImportItemEntity>

    @Query("SELECT * FROM purchase_import_items WHERE businessId = :businessId AND isDeleted = 0 ORDER BY createdAt ASC")
    suspend fun getActiveByBusiness(businessId: String): List<PurchaseImportItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: PurchaseImportItemEntity)

    @Query(
        "UPDATE purchase_import_items SET isDeleted = 1, " +
            "performedById = CASE WHEN :performedById != '' THEN :performedById ELSE performedById END, " +
            "performedByName = CASE WHEN :performedByName != '' THEN :performedByName ELSE performedByName END, " +
            "updatedAt = :timestamp, syncStatus = 'PENDING' WHERE id = :id"
    )
    suspend fun softDelete(
        id: String,
        timestamp: Long = System.currentTimeMillis(),
        performedById: String = "",
        performedByName: String = ""
    )

    @Query(
        "UPDATE purchase_import_items SET isDeleted = 1, " +
            "performedById = CASE WHEN :performedById != '' THEN :performedById ELSE performedById END, " +
            "performedByName = CASE WHEN :performedByName != '' THEN :performedByName ELSE performedByName END, " +
            "updatedAt = :timestamp, syncStatus = :syncStatus WHERE businessId = :businessId AND isDeleted = 0"
    )
    suspend fun softDeleteByBusiness(
        businessId: String,
        timestamp: Long = System.currentTimeMillis(),
        performedById: String = "",
        performedByName: String = "",
        syncStatus: String = SyncStatus.PENDING.name
    ): Int

    @Query("SELECT * FROM purchase_import_items WHERE syncStatus = 'PENDING'")
    suspend fun getPendingSync(): List<PurchaseImportItemEntity>

    @Query("UPDATE purchase_import_items SET syncStatus = 'SYNCED' WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<String>)

    @Query("SELECT COUNT(*) FROM purchase_import_items WHERE syncStatus = 'PENDING'")
    fun observePendingCount(): Flow<Int>

    @Query("DELETE FROM purchase_import_items")
    suspend fun deleteAll()
}
