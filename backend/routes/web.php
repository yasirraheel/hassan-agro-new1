<?php

use App\Http\Controllers\AdminController;
use App\Http\Middleware\AdminAuth;
use Illuminate\Support\Facades\Route;

Route::get('/', fn () => redirect()->route('admin.dashboard'));

Route::prefix('admin')->name('admin.')->group(function () {
    Route::get('/login', [AdminController::class, 'showLogin'])->name('login');
    Route::post('/login', [AdminController::class, 'login'])->name('login.submit');

    Route::middleware(AdminAuth::class)->group(function () {
        Route::post('/logout', [AdminController::class, 'logout'])->name('logout');

        Route::get('/', [AdminController::class, 'dashboard'])->name('dashboard');

        // Businesses (with custom color theme picker)
        Route::get('/businesses', [AdminController::class, 'businesses'])->name('businesses');
        Route::post('/businesses', [AdminController::class, 'storeBusiness'])->name('businesses.store');
        Route::put('/businesses/{id}', [AdminController::class, 'updateBusiness'])->name('businesses.update');
        Route::post('/businesses/{id}/verify-email', [AdminController::class, 'verifyBusinessEmail'])->name('businesses.verify');
        Route::post('/businesses/{id}/reset', [AdminController::class, 'resetBusiness'])->name('businesses.reset');
        Route::post('/businesses/snapshots/{snapshotId}/restore', [AdminController::class, 'restoreBusinessSnapshot'])->name('businesses.snapshots.restore');
        Route::delete('/businesses/{id}', [AdminController::class, 'deleteBusiness'])->name('businesses.delete');

        // Inventory / Products
        Route::get('/products', [AdminController::class, 'products'])->name('products');
        Route::post('/products', [AdminController::class, 'storeProduct'])->name('products.store');
        Route::put('/products/{id}', [AdminController::class, 'updateProduct'])->name('products.update');
        Route::post('/products/{id}/stock', [AdminController::class, 'adjustStock'])->name('products.stock');
        Route::delete('/products/{id}', [AdminController::class, 'deleteProduct'])->name('products.delete');
        Route::get('/products/export/csv', [AdminController::class, 'exportProductsCsv'])->name('products.export');

        // POS Sales & Invoices
        Route::get('/invoices', [AdminController::class, 'invoices'])->name('invoices');
        Route::get('/invoices/export/csv', [AdminController::class, 'exportInvoicesCsv'])->name('invoices.export');
        Route::get('/invoices/{id}', [AdminController::class, 'showInvoice'])->name('invoices.show');
        Route::post('/invoices/{id}/collect', [AdminController::class, 'collectCredit'])->name('invoices.collect');
        Route::post('/invoices/{id}/return', [AdminController::class, 'returnInvoice'])->name('invoices.return');

        // Customers & Credit (Udhaar) Directory
        Route::get('/customers', [AdminController::class, 'customers'])->name('customers');
        Route::post('/customers', [AdminController::class, 'storeCustomer'])->name('customers.store');
        Route::put('/customers/{id}', [AdminController::class, 'updateCustomer'])->name('customers.update');
        Route::delete('/customers/{id}', [AdminController::class, 'deleteCustomer'])->name('customers.delete');

        // Vendors, Vendor Balances & Supplier Stock Returns
        Route::get('/vendors', [AdminController::class, 'vendors'])->name('vendors');
        Route::post('/vendors', [AdminController::class, 'storeVendor'])->name('vendors.store');
        Route::put('/vendors/{id}', [AdminController::class, 'updateVendor'])->name('vendors.update');
        Route::delete('/vendors/{id}', [AdminController::class, 'deleteVendor'])->name('vendors.delete');
        Route::post('/vendors/{id}/payment', [AdminController::class, 'storeVendorPayment'])->name('vendors.payment');
        Route::post('/stock-returns', [AdminController::class, 'storeStockReturn'])->name('stock_returns.store');
        Route::post('/stock-returns/{id}/approve', [AdminController::class, 'approveStockReturn'])->name('stock_returns.approve');
        Route::post('/stock-returns/{id}/reject', [AdminController::class, 'rejectStockReturn'])->name('stock_returns.reject');

        // CSV Purchase Imports (Draft -> Approve)
        Route::get('/imports', [AdminController::class, 'imports'])->name('imports');
        Route::post('/imports', [AdminController::class, 'storeImport'])->name('imports.store');
        Route::get('/imports/{id}', [AdminController::class, 'showImport'])->name('imports.show');
        Route::delete('/imports/{id}', [AdminController::class, 'deleteImport'])->name('imports.delete');
        Route::post('/imports/{id}/items', [AdminController::class, 'storeImportItem'])->name('imports.items.store');
        Route::post('/imports/{id}/approve-all', [AdminController::class, 'approveAllImportItems'])->name('imports.approve_all');
        Route::put('/import-items/{id}', [AdminController::class, 'updateImportItem'])->name('imports.items.update');
        Route::delete('/import-items/{id}', [AdminController::class, 'deleteImportItem'])->name('imports.items.delete');
        Route::post('/import-items/{id}/approve', [AdminController::class, 'approveImportItem'])->name('imports.items.approve');

        // Expenses
        Route::get('/expenses', [AdminController::class, 'expenses'])->name('expenses');
        Route::post('/expenses', [AdminController::class, 'storeExpense'])->name('expenses.store');
        Route::put('/expenses/{id}', [AdminController::class, 'updateExpense'])->name('expenses.update');
        Route::delete('/expenses/{id}', [AdminController::class, 'deleteExpense'])->name('expenses.delete');
        Route::get('/expenses/export/csv', [AdminController::class, 'exportExpensesCsv'])->name('expenses.export');

        // Roles & Staff / Admin Users (RBAC)
        Route::get('/roles', [AdminController::class, 'roles'])->name('roles');
        Route::post('/roles', [AdminController::class, 'storeRole'])->name('roles.store');
        Route::put('/roles/{id}', [AdminController::class, 'updateRole'])->name('roles.update');
        Route::delete('/roles/{id}', [AdminController::class, 'deleteRole'])->name('roles.delete');

        Route::get('/users', [AdminController::class, 'users'])->name('users');
        Route::post('/users', [AdminController::class, 'storeUser'])->name('users.store');
        Route::put('/users/{id}', [AdminController::class, 'updateUser'])->name('users.update');
        Route::post('/users/{id}/toggle', [AdminController::class, 'toggleUser'])->name('users.toggle');
        Route::post('/users/{id}/verify-email', [AdminController::class, 'verifyUserEmail'])->name('users.verify');
        Route::post('/users/{id}/revoke-tokens', [AdminController::class, 'revokeUserTokens'])->name('users.revoke');
        Route::delete('/users/{id}', [AdminController::class, 'deleteUser'])->name('users.delete');

        // Activity Log & Deleted Records (Soft-Delete Recovery)
        Route::get('/audit-logs', [AdminController::class, 'auditLogs'])->name('audit');
        Route::get('/audit-logs/export/csv', [AdminController::class, 'exportAuditLogsCsv'])->name('audit.export');
        Route::post('/audit-logs/restore/{entityType}/{id}', [AdminController::class, 'restoreDeletedRecord'])->name('audit.restore');

        // Reports & App Sync Settings
        Route::get('/reports', [AdminController::class, 'reports'])->name('reports');
        Route::get('/settings', [AdminController::class, 'settings'])->name('settings');
        Route::put('/settings/account', [AdminController::class, 'updateAdminAccount'])->name('settings.account');
        Route::put('/settings/smtp', [AdminController::class, 'updateSmtpSettings'])->name('settings.smtp');
        Route::post('/settings/smtp/test', [AdminController::class, 'sendTestSmtpEmail'])->name('settings.smtp.test');
        Route::put('/settings/app-security', [AdminController::class, 'updateAppSecurityToggle'])->name('settings.app_security.toggle');
        Route::post('/settings/apps', [AdminController::class, 'storeAuthorizedApp'])->name('settings.apps.store');
        Route::post('/settings/apps/{id}/rotate', [AdminController::class, 'rotateAuthorizedAppKey'])->name('settings.apps.rotate');
        Route::post('/settings/apps/{id}/toggle', [AdminController::class, 'toggleAuthorizedApp'])->name('settings.apps.toggle');
        Route::post('/settings/apps/{id}/cert', [AdminController::class, 'updateAuthorizedAppCert'])->name('settings.apps.cert');
        Route::delete('/settings/apps/{id}', [AdminController::class, 'deleteAuthorizedApp'])->name('settings.apps.delete');
    });
});
