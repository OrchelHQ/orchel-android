# Credential Manager finds its Play Services provider by name (developer.android.com, 25 Nov 2026).
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }
