package com.godsofdeath.monitor.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.godsofdeath.monitor.document.AnagBossDocument;
import com.godsofdeath.monitor.document.AnagLevelDocument;
import com.godsofdeath.monitor.document.PlayerDocument;
import com.godsofdeath.monitor.dto.input.AssignmentConfigInputDTO;
import com.godsofdeath.monitor.dto.output.AssignmentStatsDTO;
import com.godsofdeath.monitor.dto.output.GenericResponseDTO;
import com.godsofdeath.monitor.repository.*;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static com.godsofdeath.monitor.service.TestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Repository simulati e un server HTTP locale al posto di Tacticus: nessun accesso esterno. */
class AssignmentServiceTest {

    private static final int CURRENT = 100;

    private final ObjectMapper mapper = new ObjectMapper();
    private final Map<Integer, List<Map<String, Object>>> seasons = new HashMap<>();
    private final List<String> calls = Collections.synchronizedList(new ArrayList<>());
    private final List<PlayerDocument> players = new ArrayList<>();
    private final Map<Integer, AnagBossDocument> bosses = new HashMap<>();
    private List<AnagLevelDocument> levels = List.of();
    private HttpServer server;
    private AssignmentService service;

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/guildRaid", ex -> {
            String path = ex.getRequestURI().getPath();
            calls.add(path);
            int season = path.equals("/guildRaid") ? CURRENT : Integer.parseInt(path.substring("/guildRaid/".length()));
            List<Map<String, Object>> entries = seasons.get(season);
            if (entries == null) {
                ex.sendResponseHeaders(404, -1);
            } else {
                byte[] body = mapper.writeValueAsBytes(Map.of("season", season, "entries", entries));
                ex.getResponseHeaders().add("Content-Type", "application/json");
                ex.sendResponseHeaders(200, body.length);
                ex.getResponseBody().write(body);
            }
            ex.close();
        });
        server.start();

        AnagBossRepository bossRepo = mock(AnagBossRepository.class);
        when(bossRepo.findById(anyInt())).thenAnswer(i -> Optional.ofNullable(bosses.get(i.<Integer>getArgument(0))));
        AnagLevelRepository levelRepo = mock(AnagLevelRepository.class);
        when(levelRepo.findAllOrderedById()).thenAnswer(i -> levels);
        BossLookupRepository lookupRepo = mock(BossLookupRepository.class);
        when(lookupRepo.findNameByUnitId(anyString())).thenReturn(Optional.empty());
        when(lookupRepo.findNameByUnitIdContains(anyString())).thenReturn(Optional.empty());
        PlayerRepository playerRepo = mock(PlayerRepository.class);
        when(playerRepo.findAllEnabled()).thenAnswer(i -> players);
        SysConfigRepository configRepo = mock(SysConfigRepository.class);
        when(configRepo.getValue("API-KEY")).thenReturn(Optional.of("test"));

        service = new AssignmentService(bossRepo, levelRepo, lookupRepo, playerRepo, configRepo,
                mock(AssignmentRepository.class), mock(HiddenSideRepository.class),
                new SeasonRankingService(playerRepo, configRepo, lookupRepo));
        ReflectionTestUtils.setField(service, "tacticusBaseUrl",
                "http://localhost:" + server.getAddress().getPort());
        seasons.put(CURRENT, List.of());
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    // ── Dati ────────────────────────────────────────────────────────────────

    private static String pid(int i) { return String.format("p%02d", i); }

    /** p01 è il più forte. I giocatori in idle non attaccano. */
    private List<Map<String, Object>> rankedAttacks(int count, Set<Integer> idle) {
        return IntStream.rangeClosed(1, count)
                .filter(i -> !idle.contains(i))
                .mapToObj(i -> boss(pid(i), "Rank", "Mythic", 1000 - i * 10L, 500))
                .collect(Collectors.toCollection(ArrayList::new));
    }

    private void addPlayers(int count) {
        IntStream.rangeClosed(1, count).forEach(i -> players.add(player(pid(i))));
    }

    private void addBoss(int id, String type) {
        AnagBossDocument b = new AnagBossDocument();
        b.setId(id);
        b.setDescrizione(type);
        b.setCodifica(type);
        b.setMiniSx(type + "Sx");
        b.setMiniDx(type + "Dx");
        bosses.put(id, b);
    }

    /** n livelli (id 1..n), un boss diverso per livello: BossA, BossB, ... */
    private AssignmentConfigInputDTO config(int n, String mode, Integer... topLevels) {
        levels = IntStream.rangeClosed(1, n).mapToObj(i -> {
            AnagLevelDocument l = new AnagLevelDocument();
            l.setId(i);
            l.setDescrizione(i <= 5 ? "L" + i : "M" + (i - 5));
            return l;
        }).toList();
        AssignmentConfigInputDTO in = new AssignmentConfigInputDTO();
        in.setMode(mode);
        in.setLevels(IntStream.rangeClosed(1, n).mapToObj(i -> {
            addBoss(i, type(i));
            var e = new AssignmentConfigInputDTO.LevelBossEntry();
            e.setLevelId(i);
            e.setBossId(i);
            e.setTopTier(Arrays.asList(topLevels).contains(i));
            return e;
        }).collect(Collectors.toList()));
        return in;
    }

    private static String type(int level) { return "Boss" + (char) ('A' + level - 1); }
    private static String key(int level)  { return level + "_" + type(level); }

    private AssignmentStatsDTO compute(AssignmentConfigInputDTO in) {
        GenericResponseDTO<AssignmentStatsDTO> res = service.computeStats(in);
        assertThat(res.getStatus()).as(res.getMessage()).hasToString("OK");
        return res.getData();
    }

    private void assertKo(AssignmentConfigInputDTO in, String message) {
        GenericResponseDTO<AssignmentStatsDTO> res = service.computeStats(in);
        assertThat(res.getStatus()).hasToString("KO");
        assertThat(res.getMessage()).contains(message);
        assertThat(res.getData()).isNull();
    }

    private static Set<String> tops(AssignmentStatsDTO s) {
        return s.getPlayerAssignments().stream().filter(p -> "TOP".equals(p.getTier()))
                .map(AssignmentStatsDTO.PlayerAssignmentDTO::getUserId).collect(Collectors.toCollection(TreeSet::new));
    }

    private static Map<String, String> of(AssignmentStatsDTO s, int player) {
        return s.getPlayerAssignments().stream().filter(p -> p.getUserId().equals(pid(player)))
                .findFirst().orElseThrow().getAssignments();
    }

    private static Set<String> recommended(AssignmentStatsDTO s, int player) {
        return of(s, player).entrySet().stream().filter(e -> "consigliato".equals(e.getValue()))
                .map(Map.Entry::getKey).collect(Collectors.toSet());
    }

    private static Set<String> keys(int... levels) {
        return Arrays.stream(levels).mapToObj(AssignmentServiceTest::key).collect(Collectors.toSet());
    }

    private static Set<String> ids(int from, int to) {
        return IntStream.rangeClosed(from, to).mapToObj(AssignmentServiceTest::pid)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    // ── Richiesta ───────────────────────────────────────────────────────────

    @Test
    void richiestaSenzaNuoviCampiEStandard() throws Exception {
        AssignmentConfigInputDTO in = Jackson2ObjectMapperBuilder.json().build()
                .readValue("{\"levels\":[{\"levelId\":1,\"bossId\":1}]}", AssignmentConfigInputDTO.class);
        assertThat(in.getLevels().get(0).isTopTier()).isFalse();
        addBoss(1, "BossA");
        addPlayers(2);

        AssignmentStatsDTO s = compute(in);

        assertThat(s.getMode()).isEqualTo("STANDARD");
        assertThat(s.getRankingSeason()).isNull();
        assertThat(s.getPlayerAssignments()).allMatch(p -> p.getTier() == null);
    }

    @Test
    void contrattoJsonDeiCampiTier() throws Exception {
        ObjectMapper json = Jackson2ObjectMapperBuilder.json().build();
        config(8, "TIER");
        addPlayers(30);
        seasons.put(99, rankedAttacks(30, Set.of()));
        AssignmentConfigInputDTO in = json.readValue("""
                {"mode":"TIER","rankingReference":"PREVIOUS","levels":[{"levelId":8,"bossId":8,"topTier":true}]}
                """, AssignmentConfigInputDTO.class);

        var out = json.readTree(json.writeValueAsString(compute(in)));

        assertThat(out.path("mode").asText()).isEqualTo("TIER");
        assertThat(out.path("rankingReference").asText()).isEqualTo("PREVIOUS");
        assertThat(out.path("rankingSeason").asInt()).isEqualTo(99);
        assertThat(out.path("bosses").path(0).path("topTier").asBoolean()).isTrue();
        assertThat(out.path("playerAssignments").path(0).path("tier").asText()).isEqualTo("TOP");
    }

    @Test
    void modalitaORiferimentoSconosciutiSonoKo() {
        assertKo(config(8, "ALTRO"), "Modalità non valida");
        AssignmentConfigInputDTO in = config(8, "TIER");
        in.setRankingReference("ALTRO");
        assertKo(in, "Classifica di riferimento non valida");
        assertThat(calls).isEmpty();
    }

    // ── Classifica di riferimento ───────────────────────────────────────────

    @Test
    void riferimentoPrecedenteDiDefaultOCorrente() {
        addPlayers(30);
        seasons.put(99, rankedAttacks(30, Set.of()));
        // Nella corrente attaccano solo gli ultimi 10
        seasons.put(CURRENT, rankedAttacks(30, IntStream.rangeClosed(1, 20).boxed().collect(Collectors.toSet())));

        AssignmentStatsDTO previous = compute(config(8, "TIER"));
        assertThat(previous.getRankingReference()).isEqualTo("PREVIOUS");
        assertThat(previous.getRankingSeason()).isEqualTo(99);
        assertThat(tops(previous)).isEqualTo(ids(1, 15));

        AssignmentConfigInputDTO in = config(8, "TIER");
        in.setRankingReference("CURRENT");
        AssignmentStatsDTO current = compute(in);
        assertThat(current.getRankingSeason()).isEqualTo(100);
        assertThat(tops(current)).isEqualTo(ids(21, 30));
    }

    @Test
    void classificaNonDisponibileOVuotaEKo() {
        addPlayers(3);
        assertKo(config(8, "TIER"), "season 99 non disponibile");

        seasons.put(99, List.of(boss(pid(1), "Rank", "Mythic", 10, 0))); // solo un killing blow
        assertKo(config(8, "TIER"), "season 99 è vuota");
    }

    // ── Gruppi ──────────────────────────────────────────────────────────────

    @Test
    void giocatoreSenzaAttacchiEMidEVieneSostituito() {
        addPlayers(30);
        seasons.put(99, rankedAttacks(30, Set.of(10)));

        AssignmentStatsDTO s = compute(config(8, "TIER"));

        Set<String> expected = ids(1, 16);
        expected.remove(pid(10));
        assertThat(tops(s)).isEqualTo(expected);
        assertThat(s.getPlayerAssignments()).filteredOn(p -> "MID".equals(p.getTier())).hasSize(15);
    }

    @Test
    void menoDiQuindiciConAttacchiValidi() {
        addPlayers(20);
        seasons.put(99, rankedAttacks(12, Set.of()));

        AssignmentStatsDTO s = compute(config(8, "TIER"));

        assertThat(tops(s)).isEqualTo(ids(1, 12));
        assertThat(s.getPlayerAssignments()).hasSize(20).allMatch(p -> p.getTier() != null);
    }

    // ── Assegnazioni ────────────────────────────────────────────────────────

    /** Nessun BossX ha battaglie: verifica anche che i boss senza storico seguano la regola. */
    @ParameterizedTest
    @CsvSource({"5,1", "8,4", "9,5", "3,1"})
    void tierSoloSugliUltimiCinqueLivelli(int count, int firstTierLevel) {
        addPlayers(30);
        seasons.put(99, rankedAttacks(30, Set.of()));

        AssignmentStatsDTO s = compute(config(count, "TIER", count));

        assertThat(s.getBosses()).allMatch(AssignmentStatsDTO.ConfiguredBossDTO::isNoStats);
        assertThat(recommended(s, 1)).isEqualTo(keys(count));
        assertThat(recommended(s, 30)).isEqualTo(keys(IntStream.range(firstTierLevel, count).toArray()));
        assertThat(of(s, 1)).hasSize(count * 3); // boss + 2 side ciascuno
        assertThat(s.getPlayerAssignments()).allSatisfy(p -> {
            assertThat(p.getAssignments().values()).doesNotContain("affrontabile");
            assertThat(p.getAssignments()).allSatisfy((k, v) -> {
                if (k.contains("__")) assertThat(v).isEqualTo("sconsigliato");
            });
        });
    }

    @Test
    void distribuzioneTreTopEDueLow() {
        addPlayers(30);
        seasons.put(99, rankedAttacks(30, Set.of()));

        AssignmentStatsDTO s = compute(config(8, "TIER", 5, 7, 8));

        assertThat(recommended(s, 15)).isEqualTo(keys(5, 7, 8));
        assertThat(recommended(s, 16)).isEqualTo(keys(4, 6));
    }

    @Test
    void nessunBossTop() {
        addPlayers(30);
        seasons.put(99, rankedAttacks(30, Set.of()));

        AssignmentStatsDTO s = compute(config(8, "TIER"));

        assertThat(recommended(s, 1)).isEmpty();
        assertThat(recommended(s, 30)).isEqualTo(keys(4, 5, 6, 7, 8));
    }

    @Test
    void flagTopIgnoratoFuoriDagliUltimiCinque() {
        addPlayers(30);
        seasons.put(99, rankedAttacks(30, Set.of()));

        AssignmentStatsDTO s = compute(config(8, "TIER", 1, 8));

        assertThat(s.getBosses()).filteredOn(AssignmentStatsDTO.ConfiguredBossDTO::isTopTier)
                .extracting(AssignmentStatsDTO.ConfiguredBossDTO::getLevelId).containsExactly(8);
        assertThat(recommended(s, 1)).isEqualTo(keys(8));
    }

    @Test
    void stessoBossSuPiuLivelli() {
        addPlayers(30);
        seasons.put(99, rankedAttacks(30, Set.of()));
        AssignmentConfigInputDTO in = config(8, "TIER", 7);
        in.getLevels().get(6).setBossId(2); // livello 7 = stesso boss del livello 2

        AssignmentStatsDTO s = compute(in);

        assertThat(of(s, 1)).containsEntry("2_BossB", "sconsigliato").containsEntry("7_BossB", "consigliato");
        assertThat(of(s, 30)).containsEntry("2_BossB", "sconsigliato").containsEntry("7_BossB", "sconsigliato");
    }

    @Test
    void bossNonRisolvibileNonFaRientrareUnLivelloPrecedente() {
        addPlayers(30);
        seasons.put(99, rankedAttacks(30, Set.of()));
        AssignmentConfigInputDTO in = config(8, "TIER");
        bosses.remove(6);

        AssignmentStatsDTO s = compute(in);

        assertThat(s.getBosses()).hasSize(7);
        assertThat(recommended(s, 30)).isEqualTo(keys(4, 5, 7, 8));
    }

    // ── Standard invariato ──────────────────────────────────────────────────

    @Test
    void standardConservaRegoleEStessoNumeroDiChiamate() {
        addPlayers(30);
        List<Map<String, Object>> entries = new ArrayList<>(rankedAttacks(30, Set.of()));
        for (int i = 1; i <= 30; i++) {
            entries.add(boss(pid(i), "BossF", "Mythic", 1000 - i * 10L, 500));
            entries.add(boss(pid(i), "BossG", "Mythic", 900 - i * 8L, 500));
            entries.add(boss(pid(i), "BossE", "Legendary", 100 + i * 7L, 500));
            entries.add(boss(pid(i), "BossD", "Legendary", 900 - i * 7L, 500));
            entries.add(side(pid(i), "BossF", "BossFSx", "Mythic", 500 - i * 10L, 500, 5000));
        }
        seasons.put(99, entries);

        AssignmentStatsDTO standard = compute(config(8, null, 8));
        int standardCalls = calls.size();
        calls.clear();
        compute(config(8, "TIER", 8));

        assertThat(standardCalls).isEqualTo(11);
        assertThat(calls).hasSize(standardCalls);
        assertThat(standard.getBosses()).noneMatch(AssignmentStatsDTO.ConfiguredBossDTO::isTopTier);
        // Bilanciamento minimo (10 per boss, 4 per side) e boss senza storico sempre sconsigliati
        assertThat(count(standard, "6_BossF")).isGreaterThanOrEqualTo(10);
        assertThat(count(standard, "6_BossF__BossFSx")).isGreaterThanOrEqualTo(4);
        assertThat(count(standard, key(8))).isZero();
        assertThat(standard.getPlayerAssignments())
                .anyMatch(p -> p.getAssignments().containsValue("affrontabile"));
    }

    private static long count(AssignmentStatsDTO s, String key) {
        return s.getPlayerAssignments().stream()
                .filter(p -> "consigliato".equals(p.getAssignments().get(key))).count();
    }
}
