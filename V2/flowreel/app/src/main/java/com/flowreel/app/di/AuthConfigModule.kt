package com.flowreel.app.di

import com.flowreel.app.BuildConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Named

/**
 * Supplies :feature:profile's `OidcAuthenticator` with the OIDC public-client
 * identifiers, for the same reason NetworkConfigModule supplies the API base
 * URL: build-variant values belong to the module that owns build variants.
 * None of these three is a secret (see SECURITY.md).
 */
@Module
@InstallIn(SingletonComponent::class)
object AuthConfigModule {

    @Provides
    @Named("oidcIssuerUrl")
    fun provideOidcIssuerUrl(): String = BuildConfig.OIDC_ISSUER_URL

    @Provides
    @Named("oidcClientId")
    fun provideOidcClientId(): String = BuildConfig.OIDC_CLIENT_ID

    @Provides
    @Named("oidcRedirectUri")
    fun provideOidcRedirectUri(): String = BuildConfig.OIDC_REDIRECT_URI
}
