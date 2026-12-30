package org.mods.gd656conquest.server.room.config;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.mods.gd656conquest.server.room.model.RoomBreakthroughBotConfig;
import org.mods.gd656conquest.server.room.model.RoomBreakthroughConfig;
import org.mods.gd656conquest.server.room.model.RoomDefinition;
import org.mods.gd656conquest.server.room.model.RoomGameplayId;
import org.mods.gd656conquest.server.room.model.RoomLifecycleState;

import static org.junit.jupiter.api.Assertions.*;

class RoomBreakthroughBotConfigTest {
    private final Gson gson = new Gson();

    @Test
    void oldAndPartialJsonUseDefaultsWithoutLosingExplicitZero() {
        JsonObject old = gson.toJsonTree(RoomBreakthroughConfig.defaults()).getAsJsonObject();
        old.remove("botConfig");
        assertEquals(RoomBreakthroughBotConfig.defaults(),
                gson.fromJson(old, RoomBreakthroughConfig.class).botConfig());
        JsonObject partial = new JsonObject();
        partial.addProperty("attackObjectiveDrive", 0.0D);
        old.add("botConfig", partial);
        RoomBreakthroughBotConfig config = gson.fromJson(old, RoomBreakthroughConfig.class).botConfig();
        assertEquals(0.0D, config.attackObjectiveDrive().doubleValue());
        assertEquals(1.0D, config.defenseObjectiveDrive().doubleValue());
        assertEquals(1.0D, config.riskWeight().doubleValue());
        assertFalse(config.allowNoHumanMatch());
    }

    @Test
    void nestedConfigCanBeEditedAndReset() {
        RoomDefinition room = new RoomDefinition("test", RoomGameplayId.BREAKTHROUGH, RoomLifecycleState.IDLE);
        var drive = RoomConfigDescriptorRegistry.find("btBotAttackObjectiveDrive").orElseThrow();
        var fill = RoomConfigDescriptorRegistry.find("btBotFillTarget").orElseThrow();
        room = RoomDefinitionScalarConfigEditor.apply(room, drive, "0", null);
        room = RoomDefinitionScalarConfigEditor.apply(room, fill, "32", null);
        assertEquals(0.0D, room.breakthroughConfig().botConfig().attackObjectiveDrive().doubleValue());
        assertEquals(32, room.breakthroughConfig().botConfig().fillTarget());
        room = RoomDefinitionScalarConfigEditor.apply(room, drive, "del", null);
        assertEquals(1.0D, room.breakthroughConfig().botConfig().attackObjectiveDrive().doubleValue());
        assertEquals(32, room.breakthroughConfig().botConfig().fillTarget());
        RoomDefinition current = room;
        assertThrows(IllegalArgumentException.class,
                () -> RoomDefinitionScalarConfigEditor.apply(current, drive, "2.1", null));
    }
}
