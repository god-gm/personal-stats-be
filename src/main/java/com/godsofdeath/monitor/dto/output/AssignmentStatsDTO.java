package com.godsofdeath.monitor.dto.output;

import lombok.Builder;
import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
@Builder
public class AssignmentStatsDTO {

    private int    currentSeason;
    /** "STANDARD" o "TIER". */
    private String mode;
    /** Solo TIER: "PREVIOUS" o "CURRENT". */
    private String rankingReference;
    /** Solo TIER: numero della season la cui classifica ha determinato i gruppi. */
    private Integer rankingSeason;
    private List<ConfiguredBossDTO> bosses;
    /** Initial assignments computed by the algorithm. */
    private List<PlayerAssignmentDTO> playerAssignments;

    @Data
    @Builder
    public static class ConfiguredBossDTO {
        private int    levelId;
        private String levelDesc;
        private int    bossId;
        private String bossDesc;
        /** API type value (e.g. "RogalDorn") used to link to the API data. */
        private String apiType;
        private double guildAverage;
        private List<PlayerStatDTO> playerStats;
        private List<MiniDTO>       minis;
        /** True when no API battle data exists yet; in STANDARD mode all assignments are forced to sconsigliato. */
        private boolean noStats;
        /** Solo TIER: true se il boss è top tier (mai fuori dagli ultimi 5 livelli). */
        private boolean topTier;
    }

    @Data
    @Builder
    public static class MiniDTO {
        private String unitId;
        private String name;
        private int    encounterIndex;
        private double guildAverage;
        private List<PlayerStatDTO> playerStats;
    }

    @Data
    @Builder
    public static class PlayerStatDTO {
        private String userId;
        private String playerName;
        private double average;
        /** Difference player average - guild average (positive = better than guild). */
        private double delta;
        private int    attackCount;
    }

    @Data
    @Builder
    public static class PlayerAssignmentDTO {
        private String userId;
        private String playerName;
        /** Solo TIER: "TOP" o "MID". */
        private String tier;
        /** Key = "bossApiType" or "bossApiType__miniUnitId", value = "consigliato"|"affrontabile"|"sconsigliato". */
        private Map<String, String> assignments;
    }
}
