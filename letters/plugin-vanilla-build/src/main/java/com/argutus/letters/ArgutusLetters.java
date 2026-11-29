package com.argutus.letters;

import com.argutus.letters.command.LettersCommand;
import com.argutus.letters.gui.LettersHub;
import com.argutus.letters.hook.CoreHook;
import com.argutus.letters.hook.HookRetryDriver;
import com.argutus.letters.hook.CrownHook;
import com.argutus.letters.hook.FaithHook;
import com.argutus.letters.hook.FactionsHook;
import com.argutus.letters.hook.NpcsHook;
import com.argutus.letters.hook.VaultHook;
import com.argutus.letters.logic.LetterMath;
import com.argutus.letters.logic.LetterRules;
import com.argutus.letters.model.LetterRec;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;

/**
 * ArgutusLetters 1.0.1 — physical letters and the couriers who carry
 * them (SPEC.md §L0–§L16, rulings R61–R66). Separate jar, softdepends
 * on ArgutusFactions / ArgutusCrown / ArgutusFaith / ArgutusNPCs /
 * ArgutusCore / ArgutusJustice / Vault and degrades per the §L1
 * matrix, stated in the enable log: no NPCs -> no citizen couriers
 * (player-carried and contract-board paths remain); no Crown -> the
 * §L7.1/§L7.2 bonuses have no ledger to land in and are absent (the
 * letter still delivers, the war still begins); no Faith -> §L7.5
 * inert; no Justice -> a stolen letter is a grievance but never a
 * court exhibit (Justice reads the physical book as evidence through
 * its own §J3 path — the book is a real item with real text).
 *
 * §L0 IS LAW: both channels are kept. This plugin adds NO delay,
 * gate, tax or hook to Factions' instant diplomacy — the instant
 * declaration is byte-identical in effect with or without Letters
 * installed (LetterRules.instantDeclarationProfile, invariant-tested).
 * The §L7 bonus package is earned ONLY by hand-carried, risk-bearing
 * letter delivery: a pouch/guaranteed-channel declaration earns ZERO
 * bonuses (R61), a carrier's private brawl voids nothing (R62),
 * Tier 0 mail expires at 30 days (R63), alliance RATIFICATION is a
 * Tier 2 instrument (R64), decoys cap at 3 per dispatch (R65), and a
 * broken seal voids the bonus while the declaration STANDS (R66).
 *
 * PUBLIC API (consumed reflectively by sibling plugins — signatures
 * deliberately stay String/UUID/boolean/double):
 *   letterState, declarationBonus (the LetterMath.bonusEligibility
 *   verdict Crown's accrual + ledger and Faith's sanction read —
 *   no consumer re-derives it), reportHostileAct (§L7.4's act log),
 *   directorMayDispatch (§L11 NEVER list), npcDeclaresByLetter.
 */
public final class ArgutusLetters extends JavaPlugin {
    private LettersManager manager;
    private HookRetryDriver hookDriver;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        FactionsHook factions = new FactionsHook(getLogger());
        CrownHook crown = new CrownHook(getLogger());
        FaithHook faith = new FaithHook(getLogger());
        NpcsHook npcs = new NpcsHook(getLogger());
        CoreHook core = new CoreHook(getLogger());
        VaultHook vault = new VaultHook(getLogger());
        // HIGH-1 (audit 2026-11-28): these enable-path available() calls are
        // LOG-ONLY verdicts — under the RetryableHook pattern a transient
        // outcome never latches, and the HookRetryDriver below is the
        // guaranteed later caller until every hook settles.
        boolean fOk = factions.available();
        boolean cOk = crown.available();
        boolean faOk = faith.available();
        boolean nOk = npcs.available();
        core.available();
        vault.available();
        hookDriver = new HookRetryDriver(this,
                java.util.List.of(factions, crown, faith, npcs, core, vault),
                getConfig().getLong("hooks.retry-interval-ticks", 300L),
                getConfig().getInt("hooks.retry-max-attempts", 40),
                name -> getLogger().info("Letters hook connected late: " + name
                        + " (subsystems reading it dynamically are live from this moment)."));
        hookDriver.start(100L);
        manager = new LettersManager(this, factions, crown, faith, npcs, core, vault);
        manager.enable();
        LettersHub hub = new LettersHub(manager);
        getServer().getPluginManager().registerEvents(hub, this);
        LettersCommand cmd = new LettersCommand(hub, manager);
        if (getCommand("letter") != null) {
            getCommand("letter").setExecutor(cmd);
            getCommand("letter").setTabCompleter(cmd);
        }
        getLogger().info("ArgutusLetters enabled - factionsHook=" + fOk + ", crownHook=" + cOk
                + ", faithHook=" + faOk + ", npcsHook=" + nOk
                + ", letters=" + manager.data().letters.size()
                + ", seals=" + manager.data().seals.size()
                + ", inTransit=" + manager.data().inTransit().size());
        if (!fOk) getLogger().warning("ArgutusLetters running WITHOUT ArgutusFactions: Tier 1/2 faction instruments are unavailable; Tier 0 player mail still runs.");
        if (!cOk) getLogger().info("ArgutusLetters running WITHOUT ArgutusCrown: the L7.1/L7.2 bonuses have no ledger to land in and are absent - letters still deliver, wars still begin (L1).");
        if (!faOk) getLogger().info("ArgutusLetters running WITHOUT ArgutusFaith: L7.5 (doctrine honors open dealing) is inert.");
        if (!nOk) getLogger().info("ArgutusLetters running WITHOUT ArgutusNPCs: no citizen couriers - player-carried and contract-board paths remain (L5.3).");
    }

    @Override
    public void onDisable() {
        if (hookDriver != null) hookDriver.stop();
        if (manager != null) manager.disable();
    }

    /** House-pattern accessor for reflective consumers. */
    public LettersManager manager() { return manager; }

    // ---------------------------------------------------------- public API

    /** The §L2 record state of a letter (DRAFT/IN_TRANSIT/DELIVERED/...), or "" when unknown. */
    public String letterState(String letterId) {
        if (manager == null || letterId == null) return "";
        LetterRec rec = manager.data().byId(letterId);
        return rec == null ? "" : rec.state;
    }

    /**
     * The §L7 verdict for a delivered declaration letter, as
     * "legitimacy|exhaustionFactor|exhaustionDays|sanction" — the ONE
     * function every consumer reads (Crown §C3 accrual modifier, Crown
     * §C4 ledger, Faith §L7.5 sanction). A guaranteed-channel letter
     * (R61) reads "0|1.0|0|false" — the empty package.
     */
    public String declarationBonus(String letterId) {
        if (manager == null || letterId == null) return "0|1.0|0|false";
        LetterRec rec = manager.data().byId(letterId);
        if (rec == null) return "0|1.0|0|false";
        LetterMath.BonusPackage pkg = manager.verdictFor(rec);
        return pkg.legitimacyDelta() + "|" + pkg.exhaustionFactor() + "|" + pkg.exhaustionDays() + "|" + pkg.sanctionEligible();
    }

    /** §L7.4: report a hostile act against a war opened by letter. Only FACTION acts void (R62). */
    public void reportHostileAct(String declarerFactionUuid, String defenderFactionUuid,
                                 long atMillis, boolean factionAct, String kind) {
        if (manager == null) return;
        manager.reportHostileAct(declarerFactionUuid, defenderFactionUuid, atMillis, factionAct, kind);
    }

    /** §L11 NEVER list: a Director actor may never dispatch — any mandate, any tier, any instrument. */
    public boolean directorMayDispatch(boolean actorIsDirector, String mandate, int tier, String instrument) {
        return LetterRules.directorMayDispatch(actorIsDirector, mandate, tier, instrument);
    }

    /** §L11: whether an NPC faction's lawful declaration travels by letter (persona share, caller's die). */
    public boolean npcDeclaresByLetter(double roll) {
        return manager != null && manager.npcWouldDeclareByLetter(roll);
    }

    /** §L11 handicap: NPC factions never offensively intercept player factions' couriers. */
    public boolean offensiveInterceptAllowed(String attackerFactionUuid, String targetFactionUuid) {
        if (manager == null) return false;
        UUID a = parse(attackerFactionUuid), t = parse(targetFactionUuid);
        if (a == null || t == null) return false;
        boolean attackerNpc = !manager.npcs().isPlayerFaction(a);
        boolean targetPlayer = manager.npcs().isPlayerFaction(t);
        return LetterRules.offensiveInterceptAllowed(attackerNpc, targetPlayer);
    }

    private static UUID parse(String s) {
        try { return s == null ? null : UUID.fromString(s); } catch (IllegalArgumentException e) { return null; }
    }
}
