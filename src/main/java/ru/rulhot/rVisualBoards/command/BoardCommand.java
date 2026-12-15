package ru.rulhot.rVisualBoards.command;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import lombok.RequiredArgsConstructor;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.exception.ArgumentParseException;
import org.incendo.cloud.exception.CommandExecutionException;
import org.incendo.cloud.exception.InvalidSyntaxException;
import org.incendo.cloud.exception.NoPermissionException;
import org.jetbrains.annotations.NotNull;
import ru.rulhot.rVisualBoards.manager.ConfigManager;
import ru.rulhot.rVisualBoards.model.Settings;
import ru.rulhot.rVisualBoards.util.logger.Logger;

import java.util.List;
import java.util.Map;
import java.util.Objects;

@RequiredArgsConstructor
public final class BoardCommand {

    public static final @NotNull String ADMIN_PERMISSION = "rvisualboards.admin";

    private final @NotNull ConfigManager config;
    private final @NotNull List<SubCommand> subCommands;

    public void register(@NotNull CommandManager<CommandSourceStack> manager, @NotNull Settings.Command settings) {
        manager.exceptionController()
                .registerHandler(NoPermissionException.class,
                        context -> config.send(SubCommand.sender(context.context()), "command.denied"))
                .registerHandler(InvalidSyntaxException.class,
                        context -> config.send(SubCommand.sender(context.context()), "command.syntax",
                                Map.of("syntax", context.exception().correctSyntax())))
                .registerHandler(ArgumentParseException.class,
                        context -> config.send(SubCommand.sender(context.context()), "command.argument",
                                Map.of("error", Objects.toString(context.exception().getCause().getMessage(), ""))))
                .registerHandler(CommandExecutionException.class, context -> {
                    Logger.error("Ошибка при выполнении команды", context.exception());
                    config.send(SubCommand.sender(context.context()), "command.failed");
                });
        var root = manager.commandBuilder(settings.name(), settings.aliases().toArray(String[]::new))
                .permission(ADMIN_PERMISSION);
        manager.command(root.handler(context -> config.send(SubCommand.sender(context), "help")));
        for (SubCommand subCommand : subCommands) {
            subCommand.register(manager, root);
        }
    }
}
