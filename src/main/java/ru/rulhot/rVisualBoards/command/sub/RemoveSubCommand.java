package ru.rulhot.rVisualBoards.command.sub;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import lombok.RequiredArgsConstructor;
import org.incendo.cloud.Command.Builder;
import org.incendo.cloud.CommandManager;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;
import ru.rulhot.rVisualBoards.command.SubCommand;
import ru.rulhot.rVisualBoards.manager.ConfigManager;
import ru.rulhot.rVisualBoards.model.PlacedBoard;
import ru.rulhot.rVisualBoards.service.BoardService;
import ru.rulhot.rVisualBoards.service.BoardService.RemoveResult;

import java.util.Map;

@RequiredArgsConstructor
public final class RemoveSubCommand implements SubCommand {

    private static final @NotNull String NAME = "remove";
    private static final @NotNull String CONFIRM = "confirm";

    private final @NotNull ConfigManager config;
    private final @NotNull BoardService boards;

    @Override
    public void register(@NotNull CommandManager<CommandSourceStack> manager, @NotNull Builder<CommandSourceStack> root) {
        var command = root.literal(NAME);
        var board = SubCommand.board(command, boards);
        manager.command(command.handler(context -> config.send(SubCommand.sender(context), "remove.usage")));
        manager.command(board.handler(context -> askConfirm(SubCommand.sender(context), SubCommand.boardId(context))));
        manager.command(board.literal(CONFIRM)
                .handler(context -> remove(SubCommand.sender(context), SubCommand.boardId(context))));
    }

    private void askConfirm(@NotNull CommandSender sender, @NotNull String id) {
        if (boards.find(id) == null) {
            config.send(sender, "board-not-found", Map.of("id", id));
            return;
        }
        config.send(sender, "remove.confirm", Map.of("id", id));
    }

    private void remove(@NotNull CommandSender sender, @NotNull String id) {
        if (!SubCommand.isReady(config, sender)) {
            return;
        }
        switch (boards.remove(id)) {
            case RemoveResult.Removed(PlacedBoard board) ->
                    config.send(sender, "remove.success", board.placeholders());
            case RemoveResult.NotFound() ->
                    config.send(sender, "board-not-found", Map.of("id", id));
        }
    }
}
