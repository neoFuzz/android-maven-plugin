/*
 * Copyright (C) 2024 CardForge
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
package com.github.cardforge.maven.plugins.android.phase09package;

import com.github.cardforge.maven.plugins.android.AbstractAndroidMojo;
import com.github.cardforge.maven.plugins.android.AndroidSigner;
import com.github.cardforge.maven.plugins.android.CommandExecutor;
import com.github.cardforge.maven.plugins.android.ExecutionException;
import com.github.cardforge.maven.plugins.android.common.AndroidExtension;
import com.github.cardforge.maven.plugins.android.configuration.Sign;
import org.apache.maven.artifact.Artifact;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.codehaus.plexus.archiver.zip.ZipArchiver;
import org.codehaus.plexus.archiver.zip.ZipUnArchiver;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.ArrayList;
import java.util.List;

/**
 * Produces an Android App Bundle ({@code .aab}) for upload to the Google Play Store.
 *
 * <p>The bundle is built in three stages:</p>
 * <ol>
 *   <li><b>aapt2 compile</b> — compiles every resource file in {@code res/} into a flat
 *       proto-format {@code .flat} file inside a staging directory.</li>
 *   <li><b>aapt2 link</b> — links the compiled resources against the platform {@code android.jar}
 *       and produces a proto-format resource table plus a {@code .ap_} zip of compiled resources.</li>
 *   <li><b>bundletool build-bundle</b> — packages the proto resources, compiled DEX, native
 *       libraries and the merged manifest into a signed or unsigned {@code .aab} file.</li>
 * </ol>
 *
 * <p>Prerequisites:</p>
 * <ul>
 *   <li>{@code aapt2} must be available in the configured build-tools (SDK ≥ 24).</li>
 *   <li>{@code bundletool} JAR must be available on the classpath or its path configured via
 *       {@code android.bundletool.jar}.</li>
 *   <li>DEX must already have been produced (e.g. by the {@code d8} goal in
 *       {@code prepare-package}).</li>
 * </ul>
 *
 * <p>Example pom configuration:</p>
 * <pre>
 * &lt;plugin&gt;
 *   &lt;groupId&gt;com.github.cardforge.maven.plugins&lt;/groupId&gt;
 *   &lt;artifactId&gt;android-maven-plugin&lt;/artifactId&gt;
 *   &lt;executions&gt;
 *     &lt;execution&gt;
 *       &lt;goals&gt;&lt;goal&gt;aab&lt;/goal&gt;&lt;/goals&gt;
 *     &lt;/execution&gt;
 *   &lt;/executions&gt;
 *   &lt;configuration&gt;
 *     &lt;sign&gt;
 *       &lt;debug&gt;false&lt;/debug&gt;
 *       &lt;keystore&gt;${project.basedir}/release.keystore&lt;/keystore&gt;
 *       &lt;storepass&gt;${env.STORE_PASS}&lt;/storepass&gt;
 *       &lt;keypass&gt;${env.KEY_PASS}&lt;/keypass&gt;
 *       &lt;alias&gt;mykey&lt;/alias&gt;
 *     &lt;/sign&gt;
 *   &lt;/configuration&gt;
 * &lt;/plugin&gt;
 * </pre>
 *
 * @author CardForge
 */
@Mojo(
    name = "aab",
    defaultPhase = LifecyclePhase.PACKAGE,
    requiresDependencyResolution = ResolutionScope.COMPILE
)
public class AabMojo extends AbstractAndroidMojo
{

    // ------------------------------------------------------------------
    // Parameters
    // ------------------------------------------------------------------

    /**
     * The output {@code .aab} file path.
     */
    @Parameter(
        property = "android.outputAab",
        defaultValue = "${project.build.directory}/${project.build.finalName}.aab"
    )
    private String outputAab;

    /**
     * Path to the {@code bundletool} JAR.
     * <p>If not set the goal looks for {@code bundletool.jar} in the SDK
     * {@code cmdline-tools/latest/lib/} directory and then on the system {@code PATH}.</p>
     */
    @Parameter( property = "android.bundletool.jar" )
    private String bundletoolJar;

    /**
     * Optional minimum SDK version passed to {@code aapt2 link}.
     * Defaults to the value from the project manifest when not set.
     */
    @Parameter( property = "android.aab.minSdkVersion" )
    private Integer aabMinSdkVersion;

    /**
     * Whether to skip this goal. Useful to disable AAB production for library modules.
     */
    @Parameter( property = "android.aab.skip", defaultValue = "false" )
    private boolean aabSkip;

    /**
     * Signing configuration — identical to the one used by the {@code apk} goal.
     */
    @Parameter
    private Sign sign;

    /** Raw {@code android.sign.debug} property fallback. */
    @Parameter( property = "android.sign.debug", defaultValue = "auto", readonly = true )
    private String signDebug;

    // ------------------------------------------------------------------
    // Internal working directories
    // ------------------------------------------------------------------

    /** aapt2 flat compiled resources staging directory. */
    private File aapt2CompiledDir;
    /** aapt2 link output directory (proto-format resources zip + R.java). */
    private File aapt2LinkedDir;
    /** base module staging directory expected by bundletool. */
    private File baseModuleDir;


    // ------------------------------------------------------------------
    // Entry point
    // ------------------------------------------------------------------

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException
    {
        if ( aabSkip )
        {
            getLog().info( "AAB generation skipped (android.aab.skip=true)." );
            return;
        }

        initWorkDirs();

        // Stage 1: compile resources with aapt2
        runAapt2Compile();

        // Stage 2: link resources with aapt2
        runAapt2Link();

        // Stage 3: assemble the base module zip for bundletool
        File baseModuleZip = assembleBaseModuleZip();

        // Stage 4: invoke bundletool to produce the .aab
        File aabFile = new File( outputAab );
        runBundletool( baseModuleZip, aabFile );

        // Stage 5: sign with release keystore if configured
        AndroidSigner signer = AndroidSigner.fromConfig( sign, signDebug );
        if ( !signer.isSignWithDebugKeyStore() && signer.hasReleaseKeystore() )
        {
            signAabWithJarsigner( aabFile, signer );
        }

        // Attach as the project artifact
        project.getArtifact().setFile( aabFile );
        getLog().info( "AAB produced: " + aabFile.getAbsolutePath() );
    }

    // ------------------------------------------------------------------
    // Working directory setup
    // ------------------------------------------------------------------

    private void initWorkDirs() throws MojoExecutionException
    {
        aapt2CompiledDir = new File( targetDirectory, "aapt2-compiled" );
        aapt2LinkedDir   = new File( targetDirectory, "aapt2-linked"   );
        baseModuleDir    = new File( targetDirectory, "aab-base-module" );

        mkdirs( aapt2CompiledDir );
        mkdirs( aapt2LinkedDir   );
        mkdirs( baseModuleDir    );
    }

    private void mkdirs( File dir ) throws MojoExecutionException
    {
        if ( !dir.exists() && !dir.mkdirs() )
        {
            throw new MojoExecutionException( "Cannot create directory: " + dir );
        }
    }


    // ------------------------------------------------------------------
    // Stage 1: aapt2 compile
    // ------------------------------------------------------------------

    /**
     * Compiles each resource file under {@code res/} into a flat binary using {@code aapt2 compile}.
     * The flat files are written to {@link #aapt2CompiledDir}.
     */
    private void runAapt2Compile() throws MojoExecutionException
    {
        if ( !resourceDirectory.exists() )
        {
            getLog().info( "No resource directory found at " + resourceDirectory + " — skipping aapt2 compile." );
            return;
        }

        getLog().info( "Running aapt2 compile on " + resourceDirectory );

        CommandExecutor executor = CommandExecutor.Factory.createDefaultCommmandExecutor();
        executor.setLogger( this.getLog() );

        List<String> commands = new ArrayList<String>();
        commands.add( "compile" );
        commands.add( "--dir" );
        commands.add( resourceDirectory.getAbsolutePath() );
        commands.add( "-o" );
        commands.add( aapt2CompiledDir.getAbsolutePath() );

        try
        {
            executor.setCaptureStdOut( true );
            executor.executeCommand( getAapt2Path(), commands, project.getBasedir(), false );
        }
        catch ( ExecutionException e )
        {
            throw new MojoExecutionException( "aapt2 compile failed: " + e.getMessage(), e );
        }
    }

    // ------------------------------------------------------------------
    // Stage 2: aapt2 link
    // ------------------------------------------------------------------

    /**
     * Links the compiled flat resources into a proto-format resources package using {@code aapt2 link}.
     * Produces {@code resources.pb} (proto resource table) and a zip of linked resources inside
     * {@link #aapt2LinkedDir}.
     */
    private void runAapt2Link() throws MojoExecutionException
    {
        getLog().info( "Running aapt2 link" );

        File androidJar;
        try
        {
            androidJar = getAndroidSdk().getAndroidJar();
        }
        catch ( MojoExecutionException e )
        {
            throw new MojoExecutionException( "Cannot resolve android.jar for aapt2 link: " + e.getMessage(), e );
        }

        File linkedResZip = new File( aapt2LinkedDir, "resources.ap_" );

        CommandExecutor executor = CommandExecutor.Factory.createDefaultCommmandExecutor();
        executor.setLogger( this.getLog() );

        List<String> commands = new ArrayList<String>();
        commands.add( "link" );
        commands.add( "--proto-format" );
        commands.add( "-o" );
        commands.add( linkedResZip.getAbsolutePath() );
        commands.add( "-I" );
        commands.add( androidJar.getAbsolutePath() );
        commands.add( "--manifest" );
        commands.add( destinationManifestFile.getAbsolutePath() );

        if ( aabMinSdkVersion != null )
        {
            commands.add( "--min-sdk-version" );
            commands.add( String.valueOf( aabMinSdkVersion ) );
        }

        // Add all compiled flat files
        File[] flatFiles = aapt2CompiledDir.listFiles();
        if ( flatFiles != null )
        {
            for ( File flat : flatFiles )
            {
                if ( flat.getName().endsWith( ".flat" ) )
                {
                    commands.add( flat.getAbsolutePath() );
                }
            }
        }

        try
        {
            executor.setCaptureStdOut( true );
            executor.executeCommand( getAapt2Path(), commands, project.getBasedir(), false );
        }
        catch ( ExecutionException e )
        {
            throw new MojoExecutionException( "aapt2 link failed: " + e.getMessage(), e );
        }
    }


    // ------------------------------------------------------------------
    // Stage 3: assemble base module zip
    // ------------------------------------------------------------------

    /**
     * Assembles the {@code base.zip} that bundletool expects.
     * <p>
     * The zip layout follows the bundletool base-module format:
     * <pre>
     *   manifest/AndroidManifest.xml   (proto-format — from aapt2 link output)
     *   resources.pb                   (proto resource table — from aapt2 link output)
     *   dex/classes.dex                (compiled DEX)
     *   res/...                        (compiled resource files — from aapt2 link output)
     * </pre>
     * </p>
     *
     * @return the assembled {@code base.zip} file
     */
    private File assembleBaseModuleZip() throws MojoExecutionException
    {
        getLog().info( "Assembling base module zip" );

        // Unpack the aapt2 link output to get resources.pb and the res/ tree.
        File linkedResZip = new File( aapt2LinkedDir, "resources.ap_" );
        File unpackedLinked = new File( aapt2LinkedDir, "unpacked" );
        mkdirs( unpackedLinked );

        try
        {
            ZipUnArchiver unarchiver = new ZipUnArchiver( linkedResZip );
            unarchiver.setDestDirectory( unpackedLinked );
            unarchiver.extract();
        }
        catch ( Exception e )
        {
            throw new MojoExecutionException( "Failed to unpack aapt2 link output: " + e.getMessage(), e );
        }

        File baseZip = new File( baseModuleDir, "base.zip" );

        try
        {
            ZipArchiver archiver = new ZipArchiver();
            archiver.setDestFile( baseZip );

            // manifest/AndroidManifest.xml — bundletool requires proto-format manifest from the link output
            File protoManifest = new File( unpackedLinked, "AndroidManifest.xml" );
            if ( protoManifest.exists() )
            {
                archiver.addFile( protoManifest, "manifest/AndroidManifest.xml" );
            }
            else
            {
                // Fallback to the pre-processed source manifest (text XML — bundletool can handle both)
                archiver.addFile( destinationManifestFile, "manifest/AndroidManifest.xml" );
            }

            // resources.pb — proto resource table
            File resourcesPb = new File( unpackedLinked, "resources.pb" );
            if ( resourcesPb.exists() )
            {
                archiver.addFile( resourcesPb, "resources.pb" );
            }

            // res/ tree from the link output
            File resDir = new File( unpackedLinked, "res" );
            if ( resDir.exists() )
            {
                archiver.addDirectory( resDir, "res/" );
            }

            // dex/classes.dex — must have been produced by d8 or dex goal
            File dexFile = new File( targetDirectory, "classes.dex" );
            if ( !dexFile.exists() )
            {
                throw new MojoExecutionException(
                    "classes.dex not found at " + dexFile + ". "
                    + "Ensure the d8 or dex goal runs before the aab goal." );
            }
            archiver.addFile( dexFile, "dex/classes.dex" );

            // Additional secondary dex files (classes2.dex, classes3.dex, ...)
            int dexIndex = 2;
            File secondaryDex = new File( targetDirectory, "classes" + dexIndex + ".dex" );
            while ( secondaryDex.exists() )
            {
                archiver.addFile( secondaryDex, "dex/classes" + dexIndex + ".dex" );
                dexIndex++;
                secondaryDex = new File( targetDirectory, "classes" + dexIndex + ".dex" );
            }

            archiver.createArchive();
        }
        catch ( MojoExecutionException e )
        {
            throw e;
        }
        catch ( Exception e )
        {
            throw new MojoExecutionException( "Failed to assemble base module zip: " + e.getMessage(), e );
        }

        return baseZip;
    }


    // ------------------------------------------------------------------
    // Stage 4: bundletool build-bundle
    // ------------------------------------------------------------------

    /**
     * Invokes {@code bundletool build-bundle} to produce the {@code .aab} file.
     *
     * @param baseModuleZip the assembled base module zip
     * @param aabFile       the desired output {@code .aab} file
     */
    private void runBundletool( File baseModuleZip, File aabFile ) throws MojoExecutionException
    {
        getLog().info( "Running bundletool build-bundle -> " + aabFile.getName() );

        String javaExe = getJavaExecutablePath();
        String bundletool = resolveBundletoolJar();

        List<String> commands = new ArrayList<String>();
        commands.add( "-jar" );
        commands.add( bundletool );
        commands.add( "build-bundle" );
        commands.add( "--modules=" + baseModuleZip.getAbsolutePath() );
        commands.add( "--output=" + aabFile.getAbsolutePath() );

        CommandExecutor executor = CommandExecutor.Factory.createDefaultCommmandExecutor();
        executor.setLogger( this.getLog() );

        getLog().debug( javaExe + " " + commands );

        try
        {
            executor.setCaptureStdOut( true );
            executor.executeCommand( javaExe, commands, project.getBasedir(), false );
        }
        catch ( ExecutionException e )
        {
            throw new MojoExecutionException( "bundletool build-bundle failed: " + e.getMessage(), e );
        }
    }

    // ------------------------------------------------------------------
    // Stage 5: optional release signing via jarsigner
    // ------------------------------------------------------------------

    /**
     * Signs the {@code .aab} in-place using {@code jarsigner} with the configured release keystore.
     */
    private void signAabWithJarsigner( File aabFile, AndroidSigner signer ) throws MojoExecutionException
    {
        getLog().info( "Signing AAB with release keystore: " + signer.getKeystore() );

        File signedAab = new File( aabFile.getParentFile(), aabFile.getName() + ".signed.tmp" );

        CommandExecutor executor = CommandExecutor.Factory.createDefaultCommmandExecutor();
        executor.setLogger( this.getLog() );

        List<String> commands = new ArrayList<String>();
        commands.add( "-sigalg" );
        commands.add( "SHA256withRSA" );
        commands.add( "-digestalg" );
        commands.add( "SHA-256" );
        commands.add( "-keystore" );
        commands.add( signer.getKeystore() );
        commands.add( "-storepass" );
        commands.add( signer.getStorepass() );
        commands.add( "-keypass" );
        commands.add( signer.getKeypass() );
        commands.add( "-signedjar" );
        commands.add( signedAab.getAbsolutePath() );
        commands.add( aabFile.getAbsolutePath() );
        commands.add( signer.getAlias() );

        try
        {
            executor.setCaptureStdOut( true );
            executor.executeCommand( getJarSignerPath(), commands, project.getBasedir(), false );
        }
        catch ( ExecutionException e )
        {
            throw new MojoExecutionException( "jarsigner failed for AAB: " + e.getMessage(), e );
        }

        aabFile.delete();
        if ( !signedAab.renameTo( aabFile ) )
        {
            throw new MojoExecutionException( "Could not rename signed AAB " + signedAab + " to " + aabFile );
        }
        getLog().info( "AAB signed successfully." );
    }


    // ------------------------------------------------------------------
    // Tool path helpers
    // ------------------------------------------------------------------

    /**
     * Returns the path to {@code aapt2} from the configured build-tools directory.
     */
    private String getAapt2Path() throws MojoExecutionException
    {
        String ext = System.getProperty( "os.name" ).toLowerCase().contains( "windows" ) ? ".exe" : "";
        File buildToolsDir = new File( getAndroidSdk().getAaptPath() ).getParentFile();
        File aapt2 = new File( buildToolsDir, "aapt2" + ext );
        if ( !aapt2.exists() )
        {
            throw new MojoExecutionException(
                "aapt2 not found at " + aapt2 + ". "
                + "Android SDK build-tools 24 or later is required for AAB support." );
        }
        return aapt2.getAbsolutePath();
    }

    /**
     * Resolves the {@code bundletool} JAR path.
     * <p>Resolution order:</p>
     * <ol>
     *   <li>Explicit {@code android.bundletool.jar} parameter.</li>
     *   <li>{@code cmdline-tools/latest/lib/bundletool.jar} inside the SDK directory.</li>
     *   <li>{@code bundletool.jar} in {@code PATH} (resolved via {@code which} / {@code where}).</li>
     * </ol>
     *
     * @return absolute path to the bundletool JAR
     * @throws MojoExecutionException if bundletool cannot be located
     */
    private String resolveBundletoolJar() throws MojoExecutionException
    {
        // 1. Explicit parameter
        if ( bundletoolJar != null && !bundletoolJar.isEmpty() )
        {
            File explicit = new File( bundletoolJar );
            if ( !explicit.exists() )
            {
                throw new MojoExecutionException( "Configured bundletool JAR not found: " + bundletoolJar );
            }
            return explicit.getAbsolutePath();
        }

        // 2. Well-known location inside the SDK
        try
        {
            File sdkRoot = getAndroidSdk().getSdkPath();
            File candidate = new File( sdkRoot, "cmdline-tools/latest/lib/bundletool.jar" );
            if ( candidate.exists() )
            {
                return candidate.getAbsolutePath();
            }
        }
        catch ( MojoExecutionException ignored )
        {
            // SDK path not resolvable — fall through to PATH search
        }

        // 3. bundletool.jar on the system PATH
        String pathEnv = System.getenv( "PATH" );
        if ( pathEnv != null )
        {
            for ( String dir : pathEnv.split( File.pathSeparator ) )
            {
                File candidate = new File( dir, "bundletool.jar" );
                if ( candidate.exists() )
                {
                    return candidate.getAbsolutePath();
                }
            }
        }

        throw new MojoExecutionException(
            "bundletool JAR not found. Configure it via <bundletoolJar>...</bundletoolJar> "
            + "or place it in <sdk>/cmdline-tools/latest/lib/ or on the system PATH.\n"
            + "Download from: https://github.com/google/bundletool/releases" );
    }

    /**
     * Returns the absolute path to the {@code java} executable for the running JVM.
     */
    private String getJavaExecutablePath()
    {
        String path = System.getenv( "PATH" );
        if ( path != null && ( path.contains( "java" ) || path.contains( "java.exe" ) ) )
        {
            return "java";
        }
        String slash = File.separator;
        String exe   = System.getProperty( "os.name" ).toLowerCase().contains( "windows" ) ? ".exe" : "";
        return System.getProperty( "java.home" ) + slash + "bin" + slash + "java" + exe;
    }

    /**
     * Returns the absolute path to the {@code jarsigner} executable for the running JVM.
     */
    private String getJarSignerPath() throws MojoExecutionException
    {
        String slash = File.separator;
        String exe   = System.getProperty( "os.name" ).toLowerCase().contains( "windows" ) ? ".exe" : "";

        // Java 9+: java.home is the JDK root
        File candidate = new File( System.getProperty( "java.home" ) + slash + "bin" + slash + "jarsigner" + exe );
        if ( candidate.exists() )
        {
            return candidate.getAbsolutePath();
        }

        // Pre-Java 9: java.home is <jdk>/jre
        File parentBin = new File( System.getProperty( "java.home" )
            + slash + ".." + slash + "bin" + slash + "jarsigner" + exe );
        if ( parentBin.exists() )
        {
            try { return parentBin.getCanonicalPath(); }
            catch ( java.io.IOException e ) { return parentBin.getAbsolutePath(); }
        }

        throw new MojoExecutionException(
            "Cannot find jarsigner. Ensure you are building with a JDK, not a JRE. "
            + "Searched: " + candidate + " and " + parentBin );
    }
}
