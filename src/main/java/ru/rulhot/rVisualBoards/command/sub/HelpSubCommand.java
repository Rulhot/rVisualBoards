package ru.rulhot.rVisualBoards.command.sub;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import lombok.RequiredArgsConstructor;
import org.incendo.cloud.Command.Builder;
import org.incendo.cloud.CommandManager;
import org.jetbrains.annotations.NotNull;
import ru.rulhot.rVisualBoards.command.SubCommand;
import ru.rulhot.rVisualBoards.manager.ConfigManager;

@RequiredArgsConstructor
public final class HelpSubCommand implements SubCommand {

    private static final @NotNull String NAME = "help";

    private final @NotNull ConfigManager config;

    @Override
    public void register(@NotNull CommandManager<CommandSourceStack> manager, @NotNull Builder<CommandSourceStack> root) {
        manager.command(root.literal(NAME).handler(context -> config.send(SubCommand.sender(context), "help")));
    }
}
