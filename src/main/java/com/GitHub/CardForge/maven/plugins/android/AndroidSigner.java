/*
 * Copyright (C) 2009 Jayway AB
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.github.cardforge.maven.plugins.android;

import com.github.cardforge.maven.plugins.android.configuration.Sign;
import org.apache.commons.lang3.StringUtils;

/**
 * Can sign Android applications (APKs) with either the debug keystore or a configured release keystore.
 *
 * @author hugo.josefson@jayway.com
 */
public class AndroidSigner
{
    public enum Debug
    {
        TRUE, FALSE, BOTH, AUTO
    }

    private final Debug debug;

    /** Release keystore path — null when no release keystore is configured. */
    private final String keystore;
    /** Keystore password. */
    private final String storepass;
    /** Key password. */
    private final String keypass;
    /** Key alias. */
    private final String alias;

    // -------------------------------------------------------------------------
    // Constructors
    // -------------------------------------------------------------------------

    /**
     * Construct from a raw debug string (legacy path — no release keystore).
     */
    public AndroidSigner( String debug )
    {
        this( debug, null, null, null, null );
    }

    /**
     * Construct from a raw debug string plus optional release keystore details.
     *
     * @param debug     one of "true", "false", "both", "auto"
     * @param keystore  path to the release keystore, or {@code null}
     * @param storepass keystore password, or {@code null}
     * @param keypass   key password, or {@code null}
     * @param alias     key alias, or {@code null}
     */
    public AndroidSigner( String debug, String keystore, String storepass, String keypass, String alias )
    {
        if ( debug == null )
        {
            throw new IllegalArgumentException( "android.sign.debug must be 'true', 'false', 'both' or 'auto'." );
        }
        try
        {
            this.debug = Debug.valueOf( debug.toUpperCase() );
        }
        catch ( IllegalArgumentException e )
        {
            throw new IllegalArgumentException( "android.sign.debug must be 'true', 'false', 'both' or 'auto'.", e );
        }
        this.keystore  = keystore;
        this.storepass = storepass;
        this.keypass   = keypass;
        this.alias     = alias;
    }

    /** Construct from an already-parsed {@link Debug} enum (no release keystore). */
    public AndroidSigner( Debug debug )
    {
        this.debug     = debug;
        this.keystore  = null;
        this.storepass = null;
        this.keypass   = null;
        this.alias     = null;
    }

    // -------------------------------------------------------------------------
    // Factory
    // -------------------------------------------------------------------------

    /**
     * Create an {@code AndroidSigner} from a {@link Sign} configuration POJO.
     * Returns a signer backed by the debug keystore when {@code sign} is {@code null}.
     */
    public static AndroidSigner fromConfig( Sign sign, String defaultDebug )
    {
        if ( sign == null )
        {
            return new AndroidSigner( defaultDebug );
        }
        String debugVal = sign.getDebug() != null ? sign.getDebug() : defaultDebug;
        return new AndroidSigner( debugVal, sign.getKeystore(), sign.getStorepass(),
                sign.getKeypass(), sign.getAlias() );
    }

    // -------------------------------------------------------------------------
    // Public API
    // -------------------------------------------------------------------------

    /**
     * Returns {@code true} when the APK should be signed with the debug keystore.
     * <p>
     * For {@code AUTO} mode: uses the debug keystore when no release keystore is configured;
     * uses the release keystore when one is provided.
     * </p>
     */
    public boolean isSignWithDebugKeyStore()
    {
        switch ( debug )
        {
            case TRUE:
                return true;
            case BOTH:
                return true;
            case FALSE:
                return false;
            case AUTO:
                // Use debug signing only when no release keystore has been configured.
                return !hasReleaseKeystore();
            default:
                throw new IllegalStateException( "Could not determine whether to sign with debug keystore." );
        }
    }

    /** Returns {@code true} when both a signed and an unsigned APK should be produced. */
    public boolean shouldCreateBothSignedAndUnsignedApk()
    {
        return debug == Debug.BOTH;
    }

    /**
     * Returns {@code true} when a release keystore has been fully configured
     * (path, storepass, keypass and alias are all non-blank).
     */
    public boolean hasReleaseKeystore()
    {
        return StringUtils.isNotBlank( keystore )
                && StringUtils.isNotBlank( storepass )
                && StringUtils.isNotBlank( keypass )
                && StringUtils.isNotBlank( alias );
    }

    /** Path to the release keystore file, or {@code null} when not configured. */
    public String getKeystore()
    {
        return keystore;
    }

    /** Keystore password, or {@code null} when not configured. */
    public String getStorepass()
    {
        return storepass;
    }

    /** Key password, or {@code null} when not configured. */
    public String getKeypass()
    {
        return keypass;
    }

    /** Key alias, or {@code null} when not configured. */
    public String getAlias()
    {
        return alias;
    }
}
