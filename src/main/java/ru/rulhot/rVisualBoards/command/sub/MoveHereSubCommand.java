package ru.rulhot.rVisualBoards.command.sub;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import lombok.RequiredArgsConstructor;
import org.incendo.cloud.Command.Builder;
import org.incendo.cloud.CommandManager;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import ru.rulhot.rVisualBoards.command.SubCommand;
import ru.rulhot.rVisualBoards.manager.ConfigManager;
import ru.rulhot.rVisualBoards.model.PlacedBoard;
import ru.rulhot.rVisualBoards.service.BoardService;
import ru.rulhot.rVisualBoards.service.BoardService.EditResult;

import java.util.Map;

@RequiredArgsConstructor
public final class MoveHereSubCommand implements SubCommand {

    private static final @NotNull String NAME = "movehere";

    private final @NotNull ConfigManager config;
    private final @NotNull BoardService boards;

    @Override
    public void register(@NotNull CommandManager<CommandSourceStack> manager, @NotNull Builder<CommandSourceStack> root) {
        var command = root.literal(NAME);
        manager.command(command.handler(context -> config.send(SubCommand.sender(context), "movehere.usage")));
        manager.command(SubCommand.board(command, boards)
                .handler(context -> move(SubCommand.sender(context), SubCommand.boardId(context))));
    }

    private void move(@NotNull CommandSender sender, @NotNull String id) {
        Player player = SubCommand.player(config, sender);
        if (player == null || !SubCommand.isReady(config, sender)) {
            return;
        }
        switch (boards.moveTo(id, player)) {
            case EditResult.Edited(PlacedBoard board) ->
                    config.send(sender, "movehere.success", board.placeholders());
            case EditResult.NotFound() ->
                    config.send(sender, "board-not-found", Map.of("id", id));
        }
    }
}
