package ru.rulhot.rVisualBoards.command.sub;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import lombok.RequiredArgsConstructor;
import org.bukkit.entity.Player;
import org.incendo.cloud.Command.Builder;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.jetbrains.annotations.NotNull;
import ru.rulhot.rVisualBoards.command.SubCommand;
import ru.rulhot.rVisualBoards.hologram.BoardHologram.Preview;
import ru.rulhot.rVisualBoards.manager.ConfigManager;
import ru.rulhot.rVisualBoards.manager.HologramManager;
import ru.rulhot.rVisualBoards.service.BoardService;
import ru.rulhot.rVisualBoards.util.SchedulerUtil;

import java.util.Locale;

@RequiredArgsConstructor
public final class PreviewSubCommand implements SubCommand {
    private final ConfigManager config;
    private final BoardService boards;
    private final HologramManager holograms;
    private final SchedulerUtil scheduler;

    @Override
    public void register(@NotNull CommandManager<CommandSourceStack> manager, @NotNull Builder<CommandSourceStack> root) {
        var command = root.literal("preview");
        var board = SubCommand.board(command, boards);
        manager.command(command.handler(context -> config.send(SubCommand.sender(context), "preview.usage")));
        manager.command(board.handler(context -> preview(context, Preview.REFRESH)));
        for (Preview mode : Preview.values()) {
            manager.command(board.literal(mode.name().toLowerCase(Locale.ROOT))
                    .handler(context -> preview(context, mode)));
        }
    }

    private void preview(CommandContext<CommandSourceStack> context, Preview mode) {
        Player player = SubCommand.player(config, SubCommand.sender(context));
        if (player == null || !SubCommand.isReady(config, player)) {
            return;
        }
        holograms.preview(SubCommand.boardId(context), player.getUniqueId(), mode, shown -> {
            if (!shown) scheduler.runFor(player, () -> config.send(player, "preview.unavailable"));
        });
    }
}
