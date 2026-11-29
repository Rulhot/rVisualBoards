package ru.rulhot.rVisualBoards.command;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.incendo.cloud.Command.Builder;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import ru.rulhot.rVisualBoards.manager.ConfigManager;
import ru.rulhot.rVisualBoards.manager.TopManager;
import ru.rulhot.rVisualBoards.model.PlacedBoard;
import ru.rulhot.rVisualBoards.service.BoardService;

import java.util.Collection;
import java.util.Map;
import java.util.function.Function;

import static org.incendo.cloud.parser.standard.StringParser.stringParser;

public interface SubCommand {

    @NotNull String BOARD = "board";
    @NotNull String TYPE = "type";
    @NotNull String LIST_SEPARATOR = ", ";

    void register(@NotNull CommandManager<CommandSourceStack> manager, @NotNull Builder<CommandSourceStack> root);

    static @NotNull Builder<CommandSourceStack> board(@NotNull Builder<CommandSourceStack> command,
                                                      @NotNull BoardService boards) {
        return command.required(BOARD, stringParser(), suggest(context -> boards.ids()));
    }

    static @NotNull String boardId(@NotNull CommandContext<CommandSourceStack> context) {
        return PlacedBoard.normalizeId(context.get(BOARD));
    }

    static @NotNull Builder<CommandSourceStack> type(@NotNull Builder<CommandSourceStack> command,
                                                     @NotNull TopManager tops) {
        return command.required(TYPE, stringParser(), suggest(context -> tops.ids()));
    }

    static @Nullable String typeId(@NotNull ConfigManager config, @NotNull TopManager tops,
                                   @NotNull CommandContext<CommandSourceStack> context) {
        String type = PlacedBoard.normalizeId(context.get(TYPE));
        if (tops.find(type) != null) {
            return type;
        }
        config.send(sender(context), "type-missing",
                Map.of("type", type, "types", String.join(LIST_SEPARATOR, tops.ids())));
        return null;
    }

    static @NotNull SuggestionProvider<CommandSourceStack> suggest(
            @NotNull Function<CommandContext<CommandSourceStack>, Collection<String>> options) {
        return SuggestionProvider.blockingStrings((context, input) -> options.apply(context));
    }

    static @NotNull CommandSender sender(@NotNull CommandContext<CommandSourceStack> context) {
        return context.sender().getSender();
    }

    static @Nullable Player player(@NotNull ConfigManager config, @NotNull CommandSender sender) {
        if (sender instanceof Player player) {
            return player;
        }
        config.send(sender, "player-only");
        return null;
    }

    static boolean isReady(@NotNull ConfigManager config, @NotNull CommandSender sender) {
        if (config.settings() != null) {
            return true;
        }
        config.send(sender, "not-ready");
        return false;
    }
}
