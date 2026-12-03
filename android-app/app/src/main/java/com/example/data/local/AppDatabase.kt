package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        BusinessEntity::class,
        CustomerEntity::class,
        ProductEntity::class,
        InvoiceEntity::class,
        InvoiceItemEntity::class,
        ExpenseEntity::class,
        VendorEntity::class,
        VendorTransactionEntity::class,
        StockReturnEntity::class,
        PurchaseImportEntity::class,
        PurchaseImportItemEntity::class
    ],
    version = 11,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun businessDao(): BusinessDao
    abstract fun customerDao(): CustomerDao
    abstract fun productDao(): ProductDao
    abstract fun invoiceDao(): InvoiceDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun vendorDao(): VendorDao
    abstract fun vendorTransactionDao(): VendorTransactionDao
    abstract fun stockReturnDao(): StockReturnDao
    abstract fun purchaseImportDao(): PurchaseImportDao
    abstract fun purchaseImportItemDao(): PurchaseImportItemDao

    companion object {
        const val DEFAULT_BUSINESS_ID = "hassan-agro-primary"

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE invoices ADD COLUMN paymentMethod TEXT NOT NULL DEFAULT 'Cash'")
                db.execSQL("ALTER TABLE invoices ADD COLUMN paymentStatus TEXT NOT NULL DEFAULT 'PAID'")
                db.execSQL("ALTER TABLE invoices ADD COLUMN amountPaid REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE invoices ADD COLUMN balanceDue REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE invoices ADD COLUMN isReturned INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE invoices SET amountPaid = grandTotal WHERE amountPaid = 0.0")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE businesses ADD COLUMN themeKey TEXT NOT NULL DEFAULT 'OCEAN'")
                db.execSQL("ALTER TABLE businesses ADD COLUMN businessType TEXT NOT NULL DEFAULT 'GENERAL'")
                db.execSQL("ALTER TABLE businesses ADD COLUMN currencySymbol TEXT NOT NULL DEFAULT 'Rs.'")
                db.execSQL("ALTER TABLE businesses ADD COLUMN trackExpiry INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE businesses ADD COLUMN trackBatch INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE businesses ADD COLUMN batchFieldLabel TEXT NOT NULL DEFAULT 'Batch / Lot'")
                db.execSQL("ALTER TABLE businesses ADD COLUMN packSizeLabel TEXT NOT NULL DEFAULT 'Unit / Size'")
                db.execSQL("ALTER TABLE businesses ADD COLUMN productCategoriesJson TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE businesses ADD COLUMN expenseCategoriesJson TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE businesses ADD COLUMN paymentMethodsJson TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE businesses ADD COLUMN pricingTierLabelsJson TEXT NOT NULL DEFAULT ''")

                db.execSQL("ALTER TABLE products ADD COLUMN performedById TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE products ADD COLUMN performedByName TEXT NOT NULL DEFAULT ''")

                db.execSQL("ALTER TABLE invoices ADD COLUMN performedById TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE invoices ADD COLUMN performedByName TEXT NOT NULL DEFAULT ''")

                db.execSQL("ALTER TABLE expenses ADD COLUMN performedById TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE expenses ADD COLUMN performedByName TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE businesses ADD COLUMN taxPresetsJson TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE businesses ADD COLUMN pricingRulesJson TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE invoices ADD COLUMN customerId TEXT NOT NULL DEFAULT ''")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `customers` (
                        `id` TEXT NOT NULL,
                        `businessId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `phone` TEXT NOT NULL DEFAULT '',
                        `email` TEXT NOT NULL DEFAULT '',
                        `address` TEXT NOT NULL DEFAULT '',
                        `pricingTier` TEXT NOT NULL DEFAULT 'RETAIL',
                        `creditLimit` REAL NOT NULL DEFAULT 0.0,
                        `openingBalance` REAL NOT NULL DEFAULT 0.0,
                        `notes` TEXT NOT NULL DEFAULT '',
                        `performedById` TEXT NOT NULL DEFAULT '',
                        `performedByName` TEXT NOT NULL DEFAULT '',
                        `createdAt` INTEGER NOT NULL DEFAULT 0,
                        `updatedAt` INTEGER NOT NULL DEFAULT 0,
                        `isDeleted` INTEGER NOT NULL DEFAULT 0,
                        `syncStatus` TEXT NOT NULL DEFAULT 'PENDING',
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_customers_businessId` ON `customers` (`businessId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_customers_businessId_phone` ON `customers` (`businessId`, `phone`)")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE invoice_items ADD COLUMN costPrice REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE invoices ADD COLUMN proofImagePath TEXT")
                db.execSQL("ALTER TABLE expenses ADD COLUMN proofImagePath TEXT")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN vendorId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE products ADD COLUMN vendorName TEXT NOT NULL DEFAULT ''")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vendors` (
                        `id` TEXT NOT NULL,
                        `businessId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `companyName` TEXT NOT NULL DEFAULT '',
                        `phone` TEXT NOT NULL DEFAULT '',
                        `email` TEXT NOT NULL DEFAULT '',
                        `address` TEXT NOT NULL DEFAULT '',
                        `openingBalance` REAL NOT NULL DEFAULT 0.0,
                        `openingProofImagePath` TEXT,
                        `notes` TEXT NOT NULL DEFAULT '',
                        `performedById` TEXT NOT NULL DEFAULT '',
                        `performedByName` TEXT NOT NULL DEFAULT '',
                        `createdAt` INTEGER NOT NULL DEFAULT 0,
                        `updatedAt` INTEGER NOT NULL DEFAULT 0,
                        `isDeleted` INTEGER NOT NULL DEFAULT 0,
                        `syncStatus` TEXT NOT NULL DEFAULT 'PENDING',
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_vendors_businessId` ON `vendors` (`businessId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_vendors_businessId_name` ON `vendors` (`businessId`, `name`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vendor_transactions` (
                        `id` TEXT NOT NULL,
                        `businessId` TEXT NOT NULL,
                        `vendorId` TEXT NOT NULL,
                        `vendorName` TEXT NOT NULL DEFAULT '',
                        `type` TEXT NOT NULL DEFAULT 'VENDOR_PAYMENT',
                        `amount` REAL NOT NULL DEFAULT 0.0,
                        `signedAmount` REAL NOT NULL DEFAULT 0.0,
                        `paymentMethod` TEXT NOT NULL DEFAULT 'Cash',
                        `referenceId` TEXT NOT NULL DEFAULT '',
                        `referenceLabel` TEXT NOT NULL DEFAULT '',
                        `notes` TEXT NOT NULL DEFAULT '',
                        `proofImagePath` TEXT,
                        `performedById` TEXT NOT NULL DEFAULT '',
                        `performedByName` TEXT NOT NULL DEFAULT '',
                        `transactionDateMillis` INTEGER NOT NULL DEFAULT 0,
                        `updatedAt` INTEGER NOT NULL DEFAULT 0,
                        `isDeleted` INTEGER NOT NULL DEFAULT 0,
                        `syncStatus` TEXT NOT NULL DEFAULT 'PENDING',
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_vendor_transactions_businessId` ON `vendor_transactions` (`businessId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_vendor_transactions_vendorId` ON `vendor_transactions` (`vendorId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_vendor_transactions_transactionDateMillis` ON `vendor_transactions` (`transactionDateMillis`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `stock_returns` (
                        `id` TEXT NOT NULL,
                        `businessId` TEXT NOT NULL,
                        `productId` TEXT NOT NULL,
                        `productName` TEXT NOT NULL,
                        `vendorId` TEXT NOT NULL DEFAULT '',
                        `vendorName` TEXT NOT NULL DEFAULT '',
                        `quantity` INTEGER NOT NULL DEFAULT 0,
                        `unitRate` REAL NOT NULL DEFAULT 0.0,
                        `grossAmount` REAL NOT NULL DEFAULT 0.0,
                        `deductionPercent` REAL NOT NULL DEFAULT 0.0,
                        `deductionAmount` REAL NOT NULL DEFAULT 0.0,
                        `cargoCharges` REAL NOT NULL DEFAULT 0.0,
                        `netRefundAmount` REAL NOT NULL DEFAULT 0.0,
                        `status` TEXT NOT NULL DEFAULT 'PENDING',
                        `settlementMode` TEXT NOT NULL DEFAULT 'NONE',
                        `refundPaymentMethod` TEXT NOT NULL DEFAULT '',
                        `reason` TEXT NOT NULL DEFAULT '',
                        `notes` TEXT NOT NULL DEFAULT '',
                        `proofImagePath` TEXT,
                        `settlementProofImagePath` TEXT,
                        `performedById` TEXT NOT NULL DEFAULT '',
                        `performedByName` TEXT NOT NULL DEFAULT '',
                        `approvedById` TEXT NOT NULL DEFAULT '',
                        `approvedByName` TEXT NOT NULL DEFAULT '',
                        `approvedAt` INTEGER NOT NULL DEFAULT 0,
                        `createdAt` INTEGER NOT NULL DEFAULT 0,
                        `updatedAt` INTEGER NOT NULL DEFAULT 0,
                        `isDeleted` INTEGER NOT NULL DEFAULT 0,
                        `syncStatus` TEXT NOT NULL DEFAULT 'PENDING',
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_returns_businessId` ON `stock_returns` (`businessId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_returns_vendorId` ON `stock_returns` (`vendorId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_returns_productId` ON `stock_returns` (`productId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_returns_status` ON `stock_returns` (`status`)")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN company TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE products ADD COLUMN policy TEXT NOT NULL DEFAULT ''")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `purchase_imports` (
                        `id` TEXT NOT NULL,
                        `businessId` TEXT NOT NULL,
                        `vendorId` TEXT NOT NULL DEFAULT '',
                        `vendorName` TEXT NOT NULL DEFAULT '',
                        `sourceLabel` TEXT NOT NULL DEFAULT '',
                        `status` TEXT NOT NULL DEFAULT 'DRAFT',
                        `notes` TEXT NOT NULL DEFAULT '',
                        `performedById` TEXT NOT NULL DEFAULT '',
                        `performedByName` TEXT NOT NULL DEFAULT '',
                        `createdAt` INTEGER NOT NULL DEFAULT 0,
                        `updatedAt` INTEGER NOT NULL DEFAULT 0,
                        `isDeleted` INTEGER NOT NULL DEFAULT 0,
                        `syncStatus` TEXT NOT NULL DEFAULT 'PENDING',
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purchase_imports_businessId` ON `purchase_imports` (`businessId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purchase_imports_vendorId` ON `purchase_imports` (`vendorId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purchase_imports_status` ON `purchase_imports` (`status`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `purchase_import_items` (
                        `id` TEXT NOT NULL,
                        `importId` TEXT NOT NULL,
                        `businessId` TEXT NOT NULL,
                        `productName` TEXT NOT NULL,
                        `packSize` TEXT NOT NULL DEFAULT '',
                        `brand` TEXT NOT NULL DEFAULT '',
                        `company` TEXT NOT NULL DEFAULT '',
                        `batchNumber` TEXT NOT NULL DEFAULT '',
                        `quantity` INTEGER NOT NULL DEFAULT 0,
                        `value` REAL NOT NULL DEFAULT 0.0,
                        `costPerUnit` REAL NOT NULL DEFAULT 0.0,
                        `policy` TEXT NOT NULL DEFAULT '',
                        `status` TEXT NOT NULL DEFAULT 'PENDING',
                        `productId` TEXT NOT NULL DEFAULT '',
                        `expenseId` TEXT NOT NULL DEFAULT '',
                        `vendorTransactionId` TEXT NOT NULL DEFAULT '',
                        `approvedById` TEXT NOT NULL DEFAULT '',
                        `approvedByName` TEXT NOT NULL DEFAULT '',
                        `approvedAtMillis` INTEGER NOT NULL DEFAULT 0,
                        `performedById` TEXT NOT NULL DEFAULT '',
                        `performedByName` TEXT NOT NULL DEFAULT '',
                        `createdAt` INTEGER NOT NULL DEFAULT 0,
                        `updatedAt` INTEGER NOT NULL DEFAULT 0,
                        `isDeleted` INTEGER NOT NULL DEFAULT 0,
                        `syncStatus` TEXT NOT NULL DEFAULT 'PENDING',
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purchase_import_items_importId` ON `purchase_import_items` (`importId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purchase_import_items_businessId` ON `purchase_import_items` (`businessId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purchase_import_items_status` ON `purchase_import_items` (`status`)")
            }
        }

        // v8: draft products for CSV purchase imports (products.isDraft).
        // Imported lines materialize as draft products in the Products
        // list; the flag syncs with the backend products.is_draft column.
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN isDraft INTEGER NOT NULL DEFAULT 0")
            }
        }

        // v9: customer dues snapshot on invoices (invoices.previousDues /
        // totalDues). Nullable REAL columns: NULL means the sale had no
        // saved customer linked (or predates the feature), so its document
        // prints no dues lines. Synced with the backend invoices
        // previous_dues / total_dues columns.
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE invoices ADD COLUMN previousDues REAL DEFAULT NULL")
                db.execSQL("ALTER TABLE invoices ADD COLUMN totalDues REAL DEFAULT NULL")
            }
        }

        // v10: dynamic pricing tiers (Round 18). businesses gains the
        // business's own tier list (pricingTiersJson: a JSON array of
        // {id, name, step}); products gains the per-tier price map
        // (tierPricesJson: a JSON object {tierId: price}). Both start
        // empty: the resolvers derive the tier list from the legacy
        // label/step fields and the price map from the four legacy
        // price columns until real values are stored, so the upgrade
        // is lossless with no data rewriting here. Synced with the
        // backend businesses.pricing_tiers_json and
        // products.tier_prices_json columns.
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE businesses ADD COLUMN pricingTiersJson TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE products ADD COLUMN tierPricesJson TEXT NOT NULL DEFAULT ''")
            }
        }

        // v11: per-tier Auto / Custom price flags (Round 19).
        // products gains tierPriceCustomJson (a JSON object
        // {tierId: true} holding only the Custom tiers). It starts
        // empty, meaning "flags never recorded": the resolver then
        // infers them live (a stored price that differs from the
        // live suggestion is Custom), exactly like the backend
        // migration's backfill, until the product is next saved or
        // a sync pull delivers the server's recorded flags.
        // Synced with the backend products.tier_price_custom_json.
        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN tierPriceCustomJson TEXT NOT NULL DEFAULT ''")
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "hassan_agro_ledger.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
