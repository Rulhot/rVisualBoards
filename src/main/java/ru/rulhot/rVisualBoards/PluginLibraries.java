package ru.rulhot.rVisualBoards;

import io.papermc.paper.plugin.loader.PluginClasspathBuilder;
import io.papermc.paper.plugin.loader.PluginLoader;
import io.papermc.paper.plugin.loader.library.impl.MavenLibraryResolver;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.graph.Dependency;
import org.eclipse.aether.repository.RemoteRepository;
import org.jetbrains.annotations.NotNull;

public final class PluginLibraries implements PluginLoader {

    private static final String MINI_TRANSLATOR = "com.github.imDaniX:MiniTranslator:v2.6.1";

    @Override
    public void classloader(@NotNull PluginClasspathBuilder builder) {
        MavenLibraryResolver resolver = new MavenLibraryResolver();
        resolver.addRepository(new RemoteRepository.Builder("jitpack", "default", "https://jitpack.io").build());
        resolver.addDependency(new Dependency(new DefaultArtifact(MINI_TRANSLATOR), null));
        builder.addLibrary(resolver);
    }
}
