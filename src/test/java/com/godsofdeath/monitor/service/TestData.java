package com.godsofdeath.monitor.service;

import com.godsofdeath.monitor.document.PlayerDocument;

import java.util.HashMap;
import java.util.Map;

/** Entry e giocatori fittizi nel formato restituito da Tacticus. */
final class TestData {

    private TestData() {}

    static PlayerDocument player(String id) {
        PlayerDocument p = new PlayerDocument();
        p.setUserId(id);
        p.setUserGameName("name-" + id);
        p.setEnabled("Y");
        return p;
    }

    static Map<String, Object> boss(String userId, String type, String rarity, long damage, long remainingHp) {
        return entry(userId, type, type, "Boss", rarity, damage, remainingHp, 1_000_000);
    }

    static Map<String, Object> side(String userId, String type, String unitId, String rarity,
                                    long damage, long remainingHp, long maxHp) {
        return entry(userId, type, unitId, "SideBoss", rarity, damage, remainingHp, maxHp);
    }

    private static Map<String, Object> entry(String userId, String type, String unitId, String encounterType,
                                             String rarity, long damage, long remainingHp, long maxHp) {
        Map<String, Object> e = new HashMap<>();
        e.put("userId", userId);
        e.put("type", type);
        e.put("unitId", unitId);
        e.put("encounterType", encounterType);
        e.put("damageType", "Battle");
        e.put("rarity", rarity);
        e.put("damageDealt", damage);
        e.put("remainingHp", remainingHp);
        e.put("maxHp", maxHp);
        e.put("encounterIndex", 0);
        return e;
    }
}
