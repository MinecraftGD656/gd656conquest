package org.mods.gd656conquest.server.social.party.application;

import org.mods.gd656conquest.server.social.party.domain.PartyAggregate;
import org.mods.gd656conquest.server.social.party.infra.PartyRepository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

final class InMemoryTestPartyRepository implements PartyRepository {
    private final Map<String, PartyAggregate> partiesById = new LinkedHashMap<>();

    @Override
    public Optional<PartyAggregate> findByPartyId(String partyId) {
        if (partyId == null || partyId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(partiesById.get(partyId.trim()));
    }

    @Override
    public Optional<PartyAggregate> findByPlayerId(UUID playerId) {
        if (playerId == null) {
            return Optional.empty();
        }
        return partiesById.values().stream().filter(party -> party.isMember(playerId)).findFirst();
    }

    @Override
    public void save(PartyAggregate party) {
        if (party == null) {
            return;
        }
        partiesById.put(party.partyId(), party);
    }

    @Override
    public void delete(String partyId) {
        if (partyId == null || partyId.isBlank()) {
            return;
        }
        partiesById.remove(partyId.trim());
    }

    @Override
    public Collection<PartyAggregate> findAll() {
        return new ArrayList<>(partiesById.values());
    }
}
