package app.pequenos.passos.android.data.db

/** Qual banco está ativo: o do modo sem conta ou o de uma conta. */
sealed interface DataScopeKey {
    val databaseName: String

    data object NoAccount : DataScopeKey {
        override val databaseName = AppDatabase.NAME
    }

    data class Account(val accountId: String) : DataScopeKey {
        override val databaseName = AppDatabase.accountName(accountId)
    }

    companion object {
        fun of(accountId: String?): DataScopeKey = if (accountId == null) NoAccount else Account(accountId)
    }
}
