package com.mag7pulse.tracker.alpaca

enum class CredentialState { NOT_CONFIGURED, CONFIGURED, VALIDATING, VALID, INVALID, ERROR }

data class AlpacaUiState(
    val credentialState: CredentialState = CredentialState.NOT_CONFIGURED,
    val keyHint: String? = null,
    val persistent: Boolean = false,
    val message: String? = null,
    val verifying: Boolean = false,
    val verification: Map<String, AlpacaSymbolVerification> = emptyMap(),
    val lastVerifiedMillis: Long? = null,
    val feedStatus: String = "Alpaca not configured",
) {
    val configured: Boolean
        get() = credentialState != CredentialState.NOT_CONFIGURED
}
