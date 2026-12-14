package app.odometrix.core.model

data class AppEnvironmentConfig(
    val environment: String,
    val defaultServerUrl: String,
    val defaultServerLabel: String,
) {
    val isStaging: Boolean
        get() = environment.equals("staging", ignoreCase = true)
}
