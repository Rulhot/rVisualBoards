package ru.rulhot.rVisualBoards.hook;

import ru.rulhot.rVisualBoards.model.PunishmentStatus;
import space.arim.libertybans.api.LibertyBans;
import space.arim.libertybans.api.PlayerVictim;
import space.arim.libertybans.api.PunishmentType;
import space.arim.libertybans.api.select.PunishmentSelector;
import space.arim.libertybans.api.select.SelectionPredicate;
import space.arim.omnibus.OmnibusProvider;

import java.util.UUID;
import java.util.concurrent.CompletionStage;

final class LibertyBansHook implements PunishmentHook {

    private final PunishmentSelector selector = OmnibusProvider.getOmnibus().getRegistry()
            .getProvider(LibertyBans.class).orElseThrow().getSelector();

    @Override
    public CompletionStage<PunishmentStatus> lookup(UUID id) {
        return selector.selectionBuilder()
                .victim(PlayerVictim.of(id))
                .types(SelectionPredicate.matchingAnyOf(PunishmentType.BAN))
                .selectActiveOnly()
                .build()
                .getAllSpecificPunishments()
                .thenApply(punishments -> punishments.stream().anyMatch(punishment -> !punishment.isExpired())
                        ? PunishmentStatus.BANNED : PunishmentStatus.NONE);
    }
}
