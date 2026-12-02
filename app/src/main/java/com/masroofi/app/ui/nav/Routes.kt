package com.masroofi.app.ui.nav

object Routes {
    const val HOME = "home"
    const val TRANSACTIONS = "transactions"
    const val CARDS = "cards"
    const val REPORTS = "reports"
    const val ME = "me"

    const val UNCATEGORIZED = "uncategorized"
    const val AMOUNTS = "amounts"
    const val CATEGORY = "category/{id}/{from}/{to}"
    fun category(id: Long, from: Long, to: Long) = "category/$id/$from/$to"

    const val ADD_ACCOUNT = "add_account"
    const val ACCOUNT = "account/{id}"
    fun account(id: Long) = "account/$id"
    const val TX = "tx/{id}"
    fun tx(id: Long) = "tx/$id"
    const val ADD_EXPENSE = "add_expense"
    const val ADD_INCOME = "add_income"
    const val TRANSFER = "transfer"
    const val REVIEW = "review"
    const val RECONCILE = "reconcile/{id}"
    fun reconcile(id: Long) = "reconcile/$id"
    const val CATEGORIES = "categories"
    const val NOTIFICATIONS = "notifications"
    const val SETTINGS = "settings"
    const val PRIVACY = "privacy"
    const val TEMPLATES = "templates"
    const val MONITORED = "monitored"
    const val ABOUT = "about"
    const val BACKUP = "backup"
}
