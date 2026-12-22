package io.github.surpsg.deltacoverage.gradle

import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.tasks.TaskProvider

/**
 * Returns a task that only triggers other tasks, registering it if needed.
 */
internal fun Project.lifecycleTask(
    name: String,
    taskDescription: String,
): TaskProvider<Task> = if (name in tasks.names) {
    tasks.named(name)
} else {
    tasks.register(name) {
        it.group = "verification"
        it.description = taskDescription
    }
}
