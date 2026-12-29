package com.godsofdeath.monitor.dto.input;

import lombok.Data;

import java.util.List;

@Data
public class AssignmentConfigInputDTO {
    /** "STANDARD" (default se assente) oppure "TIER". */
    private String mode;
    /** Solo TIER: season della classifica, "PREVIOUS" (corrente - 1, default se assente) o "CURRENT". */
    private String rankingReference;
    /** Mapping level → boss per la season configurata. */
    private List<LevelBossEntry> levels;

    @Data
    public static class LevelBossEntry {
        private int levelId;
        private int bossId;
        /** Solo TIER: true = boss top tier, altrimenti low tier. Ignorato fuori dagli ultimi 5 livelli. */
        private boolean topTier;
    }
}
