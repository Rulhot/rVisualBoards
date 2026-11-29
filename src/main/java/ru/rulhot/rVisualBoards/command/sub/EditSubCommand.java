package ru.rulhot.rVisualBoards.command.sub;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import lombok.RequiredArgsConstructor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.incendo.cloud.Command.Builder;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import ru.rulhot.rVisualBoards.command.SubCommand;
import ru.rulhot.rVisualBoards.manager.ConfigManager;
import ru.rulhot.rVisualBoards.manager.TopManager;
import ru.rulhot.rVisualBoards.model.BoardType;
import ru.rulhot.rVisualBoards.model.PlacedBoard;
import ru.rulhot.rVisualBoards.model.PlacedBoard.Direction;
import ru.rulhot.rVisualBoards.service.BoardService;
import ru.rulhot.rVisualBoards.service.BoardService.EditResult;
import ru.rulhot.rVisualBoards.util.SchedulerUtil;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.UnaryOperator;

import static org.incendo.cloud.parser.standard.DoubleParser.doubleParser;
import static org.incendo.cloud.parser.standard.StringParser.stringParser;

@RequiredArgsConstructor
public final class EditSubCommand implements SubCommand {

    private static final @NotNull String NAME = "edit";
    private static final @NotNull String DEGREES = "degrees";
    private static final @NotNull String FACTOR = "factor";
    private static final @NotNull String BLOCKS = "blocks";
    private static final @NotNull String TOP = "top";
    private static final double FULL_TURN = 360D;
    private static final double MIN_SHIFT = 0.01D;
    private static final double MAX_SHIFT = 16D;
    private static final double TELEPORT_DISTANCE = 3D;

    private final @NotNull ConfigManager config;
    private final @NotNull BoardService boards;
    private final @NotNull TopManager tops;
    private final @NotNull SchedulerUtil scheduler;

    @Override
    public void register(@NotNull CommandManager<CommandSourceStack> manager, @NotNull Builder<CommandSourceStack> root) {
        var command = root.literal(NAME);
        var board = SubCommand.board(command, boards);
        manager.command(command.handler(context -> config.send(SubCommand.sender(context), "edit.usage")));
        manager.command(board.handler(context -> info(SubCommand.sender(context), SubCommand.boardId(context))));
        manager.command(board.literal("tp").handler(this::teleport));
        manager.command(board.literal("face").handler(this::face));
        manager.command(board.literal("hide").handler(context -> edit(context, "edit.hidden",
                current -> current.withHidden(true))));
        manager.command(board.literal("show").handler(context -> edit(context, "edit.shown",
                current -> current.withHidden(false))));

        var rotate = board.literal("rotate");
        manager.command(rotate.handler(this::help));
        manager.command(rotate.required(DEGREES, doubleParser(0D, FULL_TURN))
                .handler(context -> edit(context, "edit.rotated", current -> current.rotatedTo(context.get(DEGREES)))));

        var scale = board.literal("scale");
        manager.command(scale.handler(this::help));
        manager.command(scale.required(FACTOR, doubleParser(PlacedBoard.MIN_SCALE, PlacedBoard.MAX_SCALE))
                .handler(context -> edit(context, "edit.scaled", current -> current.withScale(context.get(FACTOR)))));

        var move = board.literal("move");
        manager.command(move.handler(this::help));
        for (Direction direction : Direction.values()) {
            var shift = move.literal(direction.key());
            manager.command(shift.handler(this::help));
            manager.command(shift.required(BLOCKS, doubleParser(MIN_SHIFT, MAX_SHIFT))
                    .handler(context -> edit(context, "edit.moved",
                            current -> current.shifted(direction, context.get(BLOCKS)))));
        }

        var defaultTop = board.literal("default-top");
        manager.command(defaultTop.handler(this::help));
        manager.command(defaultTop.required(TOP, stringParser(), SubCommand.suggest(this::suggestBoardTops))
                .handler(this::setDefaultTop));

        var type = board.literal(TYPE);
        manager.command(type.handler(this::help));
        manager.command(SubCommand.type(type, tops).handler(this::setType));
    }

    private void help(@NotNull CommandContext<CommandSourceStack> context) {
        config.send(SubCommand.sender(context), "edit.help", Map.of("id", SubCommand.boardId(context)));
    }

    private void face(@NotNull CommandContext<CommandSourceStack> context) {
        Player player = SubCommand.player(config, SubCommand.sender(context));
        if (player == null) {
            return;
        }
        float viewerYaw = player.getLocation().getYaw();
        boolean snapToGrid = boards.snapToGrid();
        edit(context, "edit.rotated", current -> current.facing(viewerYaw, snapToGrid));
    }

    private void info(@NotNull CommandSender sender, @NotNull String id) {
        PlacedBoard board = board(sender, id);
        if (board == null) {
            return;
        }
        Map<String, Object> placeholders = new HashMap<>(board.placeholders());
        List<String> boardTops = boardTops(board);
        placeholders.put("tops", tops.find(board.type()) == null
                ? config.message("edit.no-file", board.placeholders())
                : String.join(LIST_SEPARATOR, boardTops));
        placeholders.put("default-top", board.defaultTop() != null ? board.defaultTop()
                : boardTops.isEmpty() ? "" : boardTops.getFirst());
        config.send(sender, "edit.info", placeholders);
        config.send(sender, "edit.help", Map.of("id", id));
    }

    private void teleport(@NotNull CommandContext<CommandSourceStack> context) {
        CommandSender sender = SubCommand.sender(context);
        Player player = SubCommand.player(config, sender);
        PlacedBoard board = player == null ? null : board(sender, SubCommand.boardId(context));
        if (player == null || board == null) {
            return;
        }
        World world = Bukkit.getWorld(board.world());
        if (world == null) {
            config.send(sender, "edit.world-not-loaded", Map.of("world", board.world()));
            return;
        }
        double distance = TELEPORT_DISTANCE * board.scale();
        UUID playerId = player.getUniqueId();
        player.teleportAsync(new Location(world, board.frontX(distance), board.y(), board.frontZ(distance),
                        board.viewerYaw(), 0F))
                .thenAccept(success -> replyTeleport(playerId, board, success));
    }

    private void replyTeleport(@NotNull UUID playerId, @NotNull PlacedBoard board, boolean success) {
        Player online = Bukkit.getPlayer(playerId);
        if (online == null) {
            return;
        }
        String message = success ? "edit.teleported" : "edit.teleport-failed";
        scheduler.runFor(online, () -> config.send(online, message, board.placeholders()));
    }

    private void setDefaultTop(@NotNull CommandContext<CommandSourceStack> context) {
        CommandSender sender = SubCommand.sender(context);
        String id = SubCommand.boardId(context);
        String topId = PlacedBoard.normalizeId(context.get(TOP));
        PlacedBoard board = board(sender, id);
        if (board == null) {
            return;
        }
        if (!boardTops(board).contains(topId)) {
            config.send(sender, "edit.top-missing", Map.of("id", id, "top", topId));
            return;
        }
        editThen(context, edited -> edited.withDefaultTop(topId),
                (target, edited) -> config.send(target, "edit.default-top", Map.of("id", id, "top", topId)));
    }

    private void setType(@NotNull CommandContext<CommandSourceStack> context) {
        String typeId = SubCommand.typeId(config, tops, context);
        BoardType type = typeId == null ? null : tops.find(typeId);
        if (type == null) {
            return;
        }
        edit(context, "edit.type", current -> {
            String defaultTop = current.defaultTop();
            boolean kept = defaultTop != null && type.topIds().contains(defaultTop);
            return current.withType(type.id()).withDefaultTop(kept ? defaultTop : null);
        });
    }

    private void edit(@NotNull CommandContext<CommandSourceStack> context, @NotNull String message,
                      @NotNull UnaryOperator<PlacedBoard> change) {
        editThen(context, change, (target, edited) -> config.send(target, message, edited.placeholders()));
    }

    private void editThen(@NotNull CommandContext<CommandSourceStack> context,
                          @NotNull UnaryOperator<PlacedBoard> change,
                          @NotNull BiConsumer<CommandSender, PlacedBoard> reply) {
        CommandSender sender = SubCommand.sender(context);
        if (!SubCommand.isReady(config, sender)) {
            return;
        }
        String id = SubCommand.boardId(context);
        switch (boards.edit(id, change)) {
            case EditResult.Edited(PlacedBoard board) -> reply.accept(sender, board);
            case EditResult.NotFound() -> notFound(sender, id);
        }
    }

    private @Nullable PlacedBoard board(@NotNull CommandSender sender, @NotNull String id) {
        PlacedBoard board = boards.find(id);
        if (board == null) {
            notFound(sender, id);
        }
        return board;
    }

    private @NotNull List<String> boardTops(@NotNull PlacedBoard board) {
        BoardType type = tops.find(board.type());
        return type == null ? List.of() : type.topIds();
    }

    private @NotNull List<String> suggestBoardTops(@NotNull CommandContext<CommandSourceStack> context) {
        PlacedBoard board = boards.find(SubCommand.boardId(context));
        return board == null ? List.of() : boardTops(board);
    }

    private void notFound(@NotNull CommandSender sender, @NotNull String id) {
        config.send(sender, "board-not-found", Map.of("id", id));
    }
}
