package ru.rulhot.rVisualBoards.command;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import lombok.RequiredArgsConstructor;
import org.incendo.cloud.CommandManager;
import org.jetbrains.annotations.NotNull;
import ru.rulhot.rVisualBoards.manager.ConfigManager;
import ru.rulhot.rVisualBoards.model.Settings;

import java.util.List;

@RequiredArgsConstructor
public final class BoardCommand {

    public static final @NotNull String ADMIN_PERMISSION = "rvisualboards.admin";

    private final @NotNull ConfigManager config;
    private final @NotNull List<SubCommand> subCommands;

    public void register(@NotNull CommandManager<CommandSourceStack> manager, @NotNull Settings.Command settings) {
        var root = manager.commandBuilder(settings.name(), settings.aliases().toArray(String[]::new))
                .permission(ADMIN_PERMISSION);
        manager.command(root.handler(context -> config.send(SubCommand.sender(context), "help")));
        for (SubCommand subCommand : subCommands) {
            subCommand.register(manager, root);
        }
    }
}
