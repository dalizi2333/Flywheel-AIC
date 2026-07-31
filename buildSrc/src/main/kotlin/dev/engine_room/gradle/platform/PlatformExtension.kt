package dev.engine_room.gradle.platform

import org.gradle.api.Project
import org.gradle.api.tasks.SourceSet

open class PlatformExtension(val project: Project) {
    // Loom is no longer used; moddev is configured directly in the build scripts.
    // These methods are kept as no-ops for any lingering callers.
    fun setupLoomMod(@Suppress("UNUSED_PARAMETER") vararg sourceSets: SourceSet) {}
    fun setupLoomRuns() {}
    fun setupTestMod(@Suppress("UNUSED_PARAMETER") sourceSet: SourceSet) {}
}
