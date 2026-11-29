package ru.rulhot.rVisualBoards.command.sub;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import lombok.RequiredArgsConstructor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.incendo.cloud.Command.Builder;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.jetbrains.annotations.NotNull;
import ru.rulhot.rVisualBoards.command.SubCommand;
import ru.rulhot.rVisualBoards.manager.ConfigManager;
import ru.rulhot.rVisualBoards.manager.TopManager;
import ru.rulhot.rVisualBoards.model.PlacedBoard;
import ru.rulhot.rVisualBoards.service.BoardService;
import ru.rulhot.rVisualBoards.service.BoardService.CreateResult;

import java.util.Map;

import static org.incendo.cloud.parser.standard.StringParser.stringParser;

@RequiredArgsConstructor
public final class CreateSubCommand implements SubCommand {

    private static final @NotNull String NAME = "create";
    private static final @NotNull String ID = "id";

    private final @NotNull ConfigManager config;
    private final @NotNull BoardService boards;
    private final @NotNull TopManager tops;

    @Override
    public void register(@NotNull CommandManager<CommandSourceStack> manager, @NotNull Builder<CommandSourceStack> root) {
        var command = root.literal(NAME);
        var withId = command.required(ID, stringParser());
        manager.command(command.handler(context -> config.send(SubCommand.sender(context), "create.usage")));
        manager.command(withId.handler(context -> config.send(SubCommand.sender(context), "create.no-type",
                Map.of("id", id(context), "types", String.join(LIST_SEPARATOR, tops.ids())))));
        manager.command(SubCommand.type(withId, tops).handler(this::create));
    }

    private void create(@NotNull CommandContext<CommandSourceStack> context) {
        CommandSender sender = SubCommand.sender(context);
        Player player = SubCommand.player(config, sender);
        if (player == null || !SubCommand.isReady(config, sender)) {
            return;
        }
        String type = SubCommand.typeId(config, tops, context);
        if (type == null) {
            return;
        }
        String id = id(context);
        switch (boards.create(id, type, player)) {
            case CreateResult.Created(PlacedBoard board) ->
                    config.send(sender, "create.success", board.placeholders());
            case CreateResult.InvalidId() -> config.send(sender, "create.invalid-id");
            case CreateResult.AlreadyExists() ->
                    config.send(sender, "create.exists", Map.of("id", id));
        }
    }

    private static @NotNull String id(@NotNull CommandContext<CommandSourceStack> context) {
        return PlacedBoard.normalizeId(context.get(ID));
    }
}
