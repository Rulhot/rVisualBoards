package ru.rulhot.rVisualBoards.hook;

import me.leoko.advancedban.manager.PunishmentManager;
import ru.rulhot.rVisualBoards.model.PunishmentStatus;

import java.util.UUID;
import java.util.concurrent.CompletionStage;

import static java.util.concurrent.CompletableFuture.completedFuture;

final class AdvancedBanHook implements PunishmentHook {

    @Override
    public CompletionStage<PunishmentStatus> lookup(UUID id) {
        var manager = PunishmentManager.get();
        var punishments = manager.getPunishments(id.toString().replace("-", ""), null, true);
        for (var punishment : punishments) {
            if (punishment.isExpired()) continue;
            switch (punishment.getType().getBasic()) {
                case BAN, IP_BAN -> { return completedFuture(PunishmentStatus.BANNED); }
                default -> { }
            }
        }
        return completedFuture(PunishmentStatus.NONE);
    }
}
