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
package com.github.cardforge.maven.plugins.android.configuration;

import org.apache.maven.plugins.annotations.Parameter;

/**
 * Configuration for signing. Only receives config parameter values, and there is no logic in here. Logic is in
 * {@link com.github.cardforge.maven.plugins.android.AndroidSigner}.
 *
 * <p>Example — debug signing (default):</p>
 * <pre>
 * &lt;sign&gt;
 *     &lt;debug&gt;auto&lt;/debug&gt;
 * &lt;/sign&gt;
 * </pre>
 *
 * <p>Example — release signing with a keystore:</p>
 * <pre>
 * &lt;sign&gt;
 *     &lt;debug&gt;false&lt;/debug&gt;
 *     &lt;keystore&gt;${project.basedir}/release.keystore&lt;/keystore&gt;
 *     &lt;storepass&gt;mystorepw&lt;/storepass&gt;
 *     &lt;keypass&gt;mykeypw&lt;/keypass&gt;
 *     &lt;alias&gt;mykey&lt;/alias&gt;
 * &lt;/sign&gt;
 * </pre>
 *
 * <p>Keystore values can also be supplied via command-line properties to keep passwords out of the pom:</p>
 * <pre>
 *   -Dandroid.sign.keystore=... -Dandroid.sign.storepass=... -Dandroid.sign.keypass=... -Dandroid.sign.alias=...
 * </pre>
 *
 * @author hugo.josefson@jayway.com
 */
public class Sign
{

    /**
     * Whether to sign with the debug keystore. Valid values are:
     * <ul>
     * <li><code>true</code>  = always sign with the debug keystore.</li>
     * <li><code>false</code> = do not sign with the debug keystore; use a release keystore if configured.</li>
     * <li><code>both</code>  = produce a debug-signed APK and an unsigned APK.</li>
     * <li><code>auto</code> (default) = sign with the debug keystore when no release keystore is configured,
     *     otherwise sign with the release keystore.</li>
     * </ul>
     */
    @Parameter( property = "android.sign.debug", defaultValue = "auto" )
    private String debug;

    /**
     * Path to the release keystore file.
     * <p>Required when {@code debug} is {@code false} or when {@code debug} is {@code auto} and you want
     * release signing to be used automatically.</p>
     */
    @Parameter( property = "android.sign.keystore" )
    private String keystore;

    /**
     * Password for the keystore.
     * <p>Can be supplied via {@code -Dandroid.sign.storepass=...} to avoid storing passwords in the pom.</p>
     */
    @Parameter( property = "android.sign.storepass" )
    private String storepass;

    /**
     * Password for the signing key inside the keystore.
     * <p>Can be supplied via {@code -Dandroid.sign.keypass=...} to avoid storing passwords in the pom.</p>
     */
    @Parameter( property = "android.sign.keypass" )
    private String keypass;

    /**
     * Alias of the signing key inside the keystore.
     */
    @Parameter( property = "android.sign.alias" )
    private String alias;

    public String getDebug()
    {
        return debug;
    }

    public String getKeystore()
    {
        return keystore;
    }

    public String getStorepass()
    {
        return storepass;
    }

    public String getKeypass()
    {
        return keypass;
    }

    public String getAlias()
    {
        return alias;
    }
}
