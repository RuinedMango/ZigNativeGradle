package com.ruinedmango;

import java.io.File;
import java.util.List;
import java.util.stream.Collectors;

import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Copy;
import org.gradle.api.tasks.Exec;
import org.gradle.api.tasks.TaskProvider;

public class ZigNativePlugin implements Plugin<Project> {
	@Override
	public void apply(Project project) {
		// Create the extension
		ZigExtension ext = project.getExtensions().create("zigConfig", ZigExtension.class);

		// Register aggregate task
		TaskProvider<?> zigBuildAll = project.getTasks().register("zigBuildAll", task -> {
			task.setGroup("zig");
			task.setDescription("Build Zig for all configured targets");
			task.doFirst(t -> t.getLogger().lifecycle("🚀 Starting all Zig builds..."));
			task.doLast(t -> t.getLogger().lifecycle("🎯 All Zig builds completed."));
		});

		// Register individual Zig Exec tasks lazily
		project.afterEvaluate(p -> {
			List<String> targets = ext.getPlatforms().get();

			List<TaskProvider<Exec>> zigTasks = targets.stream()
					.map(target -> project.getTasks().register("zigBuild_" + target, Exec.class, t -> {
						t.setGroup("zig");
						t.setDescription("Build Zig project for target: " + target);

						// Capture files at configuration time
						File workingDir = ext.getZigProjectDir().getAsFile().get();
						t.setWorkingDir(workingDir);

						t.commandLine("zig", "build", "-Doptimize=ReleaseFast", "-Dtarget=" + target);

						// Force execution every time (up-to-date check)
						t.getOutputs().upToDateWhen(task1 -> false);

						t.doFirst(task1 -> task1.getLogger().lifecycle("🏗️ Building for " + target));
						t.doLast(task1 -> task1.getLogger().lifecycle("✅ Finished building for " + target));
					})).collect(Collectors.toList());

			// Make zigBuildAll depend on all child tasks
			zigBuildAll.configure(task -> task.dependsOn(zigTasks));
		});

		// Copy task
		TaskProvider<Copy> copyZigOutput = project.getTasks().register("copyZigOutput", Copy.class, task -> {
			task.setGroup("zig");
			task.setDescription("Copies Zig output folders (except lib) into resources.");

			// Source: top-level zig-out directory
			task.from(project.provider(() -> new File(ext.getZigProjectDir().getAsFile().get(), "zig-out")), spec -> {
				// Only include top-level directories and their content (exclude files directly
				// in zig-out root)
				spec.include("*/**");
				// Exclude the top-level 'lib' directory entirely
				spec.exclude("lib/**");
			});

			// Destination: src/main/resources/<outputResourcePath>
			task.into(project.provider(() -> new File(project.getProjectDir(),
					"src/main/resources/" + ext.getOutputResourcePath().get())));

			task.dependsOn(zigBuildAll);
		});

		// Attach copy to processResources
		project.getTasks().named("processResources").configure(task -> task.dependsOn(copyZigOutput));
	}

	public static abstract class ZigExtension {
		public abstract DirectoryProperty getZigProjectDir();

		public abstract Property<String> getOutputResourcePath();

		public abstract ListProperty<String> getPlatforms();
	}
}
