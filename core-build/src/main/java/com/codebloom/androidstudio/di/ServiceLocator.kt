package com.codebloom.androidstudio.di

import android.content.Context
import com.codebloom.androidstudio.common.DefaultDispatcherProvider
import com.codebloom.androidstudio.common.DispatcherProvider
import com.codebloom.androidstudio.data.dependency.CacheLayout
import com.codebloom.androidstudio.data.dependency.DependencyCache
import com.codebloom.androidstudio.data.dependency.DependencyLock
import com.codebloom.androidstudio.data.dependency.GradleModuleParser
import com.codebloom.androidstudio.data.dependency.GraphResolver
import com.codebloom.androidstudio.data.dependency.HttpFetcher
import com.codebloom.androidstudio.data.dependency.MavenMetadataParser
import com.codebloom.androidstudio.data.dependency.PomParser
import com.codebloom.androidstudio.data.dependency.RepositoryManager
import com.codebloom.androidstudio.data.dependency.VerificationMetadata
import com.codebloom.androidstudio.data.repository.BuildHistoryRepository
import com.codebloom.androidstudio.data.repository.ProjectRepository
import com.codebloom.androidstudio.data.repository.SessionRepository
import com.codebloom.androidstudio.data.repository.SettingsRepository
import com.codebloom.androidstudio.domain.usecase.CreateProjectUseCase
import com.codebloom.androidstudio.domain.usecase.DeleteProjectUseCase
import com.codebloom.androidstudio.toolchain.AndroidJarExtractor
import com.codebloom.androidstudio.toolchain.KeystoreExtractor
import com.codebloom.androidstudio.toolchain.ToolchainManager
import java.io.File

/**
 * ServiceLocator v2 —
 * ─── v2) ───
 * • graphResolver → artifact)
 * • mavenMetadataParser → maven-metadata.xml dynamic versions
 * • gradleModuleParser → module (variant-aware)
 *  • cacheLayout         → SHA1-based cache path
 * • dependencyLockFor() → factory lock file per project
 * • verificationMetadataFor() → factory SHA-256 verification
 * ─── ───
 * • dependencyResolver
 * • dependencyCache CacheLayout
 */
object ServiceLocator {

    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun context(): Context = appContext
        ?: throw IllegalStateException("ServiceLocator not initialized")

    val dispatcherProvider: DispatcherProvider by lazy { DefaultDispatcherProvider() }

    // ═══════════════════════════════════════════════════════════
    //  Repository layer
    // ═══════════════════════════════════════════════════════════

    val projectRepository: ProjectRepository by lazy { ProjectRepository(context()) }
    val buildHistoryRepository: BuildHistoryRepository by lazy { BuildHistoryRepository(context()) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(context()) }
    val sessionRepository: SessionRepository by lazy { SessionRepository(context()) }

    // ═══════════════════════════════════════════════════════════
    //  Toolchain
    // ═══════════════════════════════════════════════════════════

    val toolchainManager: ToolchainManager by lazy { ToolchainManager(context()) }
    val androidJarExtractor: AndroidJarExtractor by lazy { AndroidJarExtractor(context()) }
    val keystoreExtractor: KeystoreExtractor by lazy { KeystoreExtractor(context()) }

    // ═══════════════════════════════════════════════════════════
    //  Dependency layer
    // ═══════════════════════════════════════════════════════════

    /** Legacy cache — backward compatible with CacheLayout */
    val dependencyCache: DependencyCache by lazy { DependencyCache(context()) }

    /** New layout for direct access to SHA1-based paths */
    val cacheLayout: CacheLayout by lazy {
        CacheLayout(File(context().filesDir, "deps-cache"))
    }

    val repositoryManager: RepositoryManager by lazy { RepositoryManager(context()) }
    val httpFetcher: HttpFetcher by lazy { HttpFetcher() }

    val mavenMetadataParser: MavenMetadataParser by lazy { MavenMetadataParser() }
    val gradleModuleParser: GradleModuleParser by lazy { GradleModuleParser() }

    val pomParser: PomParser by lazy {
        PomParser(dependencyCache, httpFetcher, repositoryManager)
    }

    // ═══════════════════════════════════════════════════════════
    // ⭐ GraphResolver
    // ═══════════════════════════════════════════════════════════

    val graphResolver: GraphResolver by lazy {
        GraphResolver(
            pomParser = pomParser,
            metadataParser = mavenMetadataParser,
            fetcher = httpFetcher,
            repos = repositoryManager
        )
    }

    // ═══════════════════════════════════════════════════════════
    //  Cached resolvers + cache infrastructure
    // ═══════════════════════════════════════════════════════════

    /** Root directory for all build cache entries */
    val buildCacheRoot: File by lazy {
        File(context().filesDir, "build-cache").apply { mkdirs() }
    }

    /** Module (.module file) disk cache — avoids re-fetching every build */
    val moduleCache: com.codebloom.androidstudio.data.dependency.ModuleCacheManager by lazy {
        com.codebloom.androidstudio.data.dependency.ModuleCacheManager(
            File(context().filesDir, "module-cache")
        )
    }

    /** Resilient HTTP fetcher with resume + integrity check */
    val resilientFetcher: com.codebloom.androidstudio.data.dependency.HttpFetcherResilient by lazy {
        com.codebloom.androidstudio.data.dependency.HttpFetcherResilient()
    }

    /** Cached graph resolver — the primary entry point for build pipelines */
    val cachedGraphResolver: com.codebloom.androidstudio.data.dependency.CachedGraphResolver by lazy {
        com.codebloom.androidstudio.data.dependency.CachedGraphResolver(
            resolver = graphResolver,
            cacheRoot = buildCacheRoot
        )
    }

    // P3-FIX: removed deprecated dependencyResolver
    // ═══════════════════════════════════════════════════════════
    //  Per-project factories
    // ═══════════════════════════════════════════════════════════

    /** Lock file per project */
    fun dependencyLockFor(projectDir: File): DependencyLock =
        DependencyLock(projectDir)

    /** Verification metadata per project */
    fun verificationMetadataFor(projectDir: File): VerificationMetadata =
        VerificationMetadata(projectDir)

    // ═══════════════════════════════════════════════════════════
    //  UseCases
    // ═══════════════════════════════════════════════════════════

    val createProjectUseCase: CreateProjectUseCase by lazy {
        CreateProjectUseCase(context(), projectRepository)
    }

    val deleteProjectUseCase: DeleteProjectUseCase by lazy {
        DeleteProjectUseCase(projectRepository)
    }
}
