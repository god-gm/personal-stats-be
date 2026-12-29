package com.godsofdeath.monitor.service;

import com.godsofdeath.monitor.document.PlayerDocument;
import com.godsofdeath.monitor.dto.output.PlayerRankDTO;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.godsofdeath.monitor.service.TestData.*;
import static org.assertj.core.api.Assertions.assertThat;

class SeasonRankingServiceTest {

    // computeRanking non fa I/O: le dipendenze non servono
    private final SeasonRankingService service = new SeasonRankingService(null, null, null);

    private Map<String, PlayerRankDTO> rank(List<Map<String, Object>> entries, String... userIds) {
        return service.computeRanking(entries, players(userIds)).stream()
                .collect(Collectors.toMap(PlayerRankDTO::getUserId, Function.identity()));
    }

    static Map<String, PlayerDocument> players(String... ids) {
        Map<String, PlayerDocument> m = new LinkedHashMap<>();
        for (String id : ids) m.put(id, player(id));
        return m;
    }

    @Test
    void pciPesatoSugliAttacchi() {
        // Boss X: a=300, b=100 -> media 200, scarti +50% / -50%.
        // Boss Y: a=100,100 b=400 -> media 200, scarti -50% (2 attacchi) / +100% (1 attacco).
        // a = (0.5*1 - 0.5*2)/3 = -16.67%; b = (-0.5 + 1)/2 = +25%.
        var r = rank(List.of(
                boss("a", "X", "Mythic", 300, 1000), boss("b", "X", "Mythic", 100, 900),
                boss("a", "Y", "Mythic", 100, 1000), boss("a", "Y", "Mythic", 100, 900),
                boss("b", "Y", "Mythic", 400, 500)), "a", "b");

        assertThat(r.get("a").getPciPercent()).isEqualTo(-16.67);
        assertThat(r.get("a").getValidAttackCount()).isEqualTo(3);
        assertThat(r.get("b").getPciPercent()).isEqualTo(25.0);
    }

    @Test
    void bombeEKillingBlowEsclusi() {
        Map<String, Object> bomb = boss("a", "X", "Mythic", 9999, 500);
        bomb.put("damageType", "Bomb");
        var r = rank(List.of(
                boss("a", "X", "Mythic", 200, 1000), boss("b", "X", "Mythic", 200, 800),
                bomb, boss("a", "X", "Mythic", 5, 0)), "a", "b");

        assertThat(r.get("a").getPciPercent()).isZero();
        assertThat(r.get("a").getValidAttackCount()).isEqualTo(1);
    }

    @Test
    void sideUccisoInUnColpoInclusoAltriKillingBlowNo() {
        var r = rank(List.of(
                side("a", "X", "M1", "Mythic", 1000, 0, 1000),   // one-shot: valido
                side("b", "X", "M1", "Mythic", 400, 0, 1000)),   // killing blow: escluso
                "a", "b");

        assertThat(r.get("a").getValidAttackCount()).isEqualTo(1);
        assertThat(r.get("b").getValidAttackCount()).isZero();
    }

    @Test
    void soloUltimiDueLegendary() {
        var r = rank(List.of(
                boss("a", "L1", "Legendary", 100, 1000),
                boss("a", "L2", "Legendary", 100, 1000),
                boss("a", "L3", "Legendary", 100, 1000)), "a");

        assertThat(r.get("a").getValidAttackCount()).isEqualTo(2);
    }

    @Test
    void giocatoreSenzaAttacchiAZeroSopraChiESottoLaMedia() {
        List<PlayerRankDTO> ranking = service.computeRanking(List.of(
                boss("a", "X", "Mythic", 300, 1000), boss("b", "X", "Mythic", 100, 900)),
                players("a", "b", "idle"));

        assertThat(ranking).extracting(PlayerRankDTO::getUserId).containsExactly("a", "idle", "b");
        assertThat(ranking.get(1).getPciPercent()).isZero();
        assertThat(ranking.get(1).getValidAttackCount()).isZero();
    }
}
