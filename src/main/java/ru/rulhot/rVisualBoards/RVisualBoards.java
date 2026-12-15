package ru.rulhot.rVisualBoards;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.incendo.cloud.paper.PaperCommandManager;
import org.jetbrains.annotations.Nullable;
import ru.rulhot.rVisualBoards.command.BoardCommand;
import ru.rulhot.rVisualBoards.command.sub.CreateSubCommand;
import ru.rulhot.rVisualBoards.command.sub.EditSubCommand;
import ru.rulhot.rVisualBoards.command.sub.HelpSubCommand;
import ru.rulhot.rVisualBoards.command.sub.ListSubCommand;
import ru.rulhot.rVisualBoards.command.sub.MoveHereSubCommand;
import ru.rulhot.rVisualBoards.command.sub.ReloadSubCommand;
import ru.rulhot.rVisualBoards.command.sub.RemoveSubCommand;
import ru.rulhot.rVisualBoards.command.sub.PreviewSubCommand;
import ru.rulhot.rVisualBoards.hologram.HologramKeys;
import ru.rulhot.rVisualBoards.hook.MiniPlaceholdersHook;
import ru.rulhot.rVisualBoards.hook.ResourcePackHooks;
import ru.rulhot.rVisualBoards.listener.HologramClickListener;
import ru.rulhot.rVisualBoards.listener.HologramSwingListener;
import ru.rulhot.rVisualBoards.listener.HologramScrollListener;
import ru.rulhot.rVisualBoards.listener.ViewerListener;
import ru.rulhot.rVisualBoards.listener.WorldListener;
import ru.rulhot.rVisualBoards.manager.ConfigManager;
import ru.rulhot.rVisualBoards.manager.HologramManager;
import ru.rulhot.rVisualBoards.manager.TopManager;
import ru.rulhot.rVisualBoards.service.BoardService;
import ru.rulhot.rVisualBoards.service.LeaderboardService;
import ru.rulhot.rVisualBoards.service.ReloadService;
import ru.rulhot.rVisualBoards.storage.BoardRepository;
import ru.rulhot.rVisualBoards.util.Metrics;
import ru.rulhot.rVisualBoards.util.MessageUtil;
import ru.rulhot.rVisualBoards.util.SchedulerUtil;
import ru.rulhot.rVisualBoards.util.UpdateChecker;
import ru.rulhot.rVisualBoards.util.logger.Logger;

import java.util.List;

public final class RVisualBoards extends JavaPlugin {

    private static final int BSTATS_ID = 34351;
    private @Nullable ReloadService reloadService;
    private @Nullable Metrics metrics;
    private @Nullable PacketListenerCommon clickListener;
    private @Nullable Permission adminPermission;

    @Override
    public void onEnable() {
        Logger.setup(this);
        PluginManager pluginManager = getServer().getPluginManager();
        MessageUtil.setMiniPlaceholders(MiniPlaceholdersHook.find(pluginManager));
        MessageUtil.setGlyphs(ResourcePackHooks.find(pluginManager));
        SchedulerUtil scheduler = new SchedulerUtil(this);
        HologramKeys keys = HologramKeys.create(this);

        ConfigManager config = new ConfigManager(this);
        TopManager tops = new TopManager(this, getFile());
        BoardRepository boards = new BoardRepository(this, scheduler);
        LeaderboardService leaderboards = new LeaderboardService(scheduler);
        HologramManager holograms = new HologramManager(this, scheduler, keys, config, tops, leaderboards, boards);
        BoardService boardService = new BoardService(config, boards, holograms);
        reloadService = new ReloadService(scheduler, config, tops, boards, leaderboards, holograms);

        if (pluginManager.getPermission(BoardCommand.ADMIN_PERMISSION) == null) {
            adminPermission = new Permission(BoardCommand.ADMIN_PERMISSION, PermissionDefault.OP);
            pluginManager.addPermission(adminPermission);
        }
        clickListener = PacketEvents.getAPI().getEventManager()
                .registerListener(new HologramClickListener(holograms, scheduler));
        pluginManager.registerEvents(new HologramScrollListener(holograms), this);
        pluginManager.registerEvents(new HologramSwingListener(holograms), this);
        pluginManager.registerEvents(new ViewerListener(holograms), this);
        pluginManager.registerEvents(new WorldListener(holograms), this);

        BoardCommand command = new BoardCommand(config, List.of(
                new HelpSubCommand(config),
                new PreviewSubCommand(config, boardService, holograms, scheduler),
                new CreateSubCommand(config, boardService, tops),
                new MoveHereSubCommand(config, boardService),
                new RemoveSubCommand(config, boardService),
                new EditSubCommand(config, boardService, tops, scheduler),
                new ListSubCommand(config, boardService),
                new ReloadSubCommand(config, reloadService, scheduler)));
        ConfigManager.Startup startup = config.readStartup();
        var commandManager = PaperCommandManager.builder()
                .executionCoordinator(ExecutionCoordinator.simpleCoordinator())
                .buildOnEnable(this);
        command.register(commandManager, startup.command());

        if (startup.metrics()) {
            metrics = new Metrics(this, BSTATS_ID);
        }
        if (startup.updateCheck()) {
            new UpdateChecker(getPluginMeta().getVersion()).check();
        }
        reloadService.start();
    }

    @Override
    public void onDisable() {
        MessageUtil.setMiniPlaceholders(null);
        MessageUtil.setGlyphs(null);
        if (clickListener != null) {
            PacketEvents.getAPI().getEventManager().unregisterListener(clickListener);
            clickListener = null;
        }
        if (metrics != null) {
            metrics.shutdown();
            metrics = null;
        }
        if (reloadService != null) {
            reloadService.shutdown();
            reloadService = null;
        }
        PluginManager plugins = getServer().getPluginManager();
        if (adminPermission != null && plugins.getPermission(adminPermission.getName()) == adminPermission) {
            plugins.removePermission(adminPermission);
        }
        adminPermission = null;
    }

}
