package com.example

import com.example.data.repository.GameRepository
import com.example.engine.CombatEngine
import com.example.engine.CombatPhase
import com.example.engine.CombatResolutionEngine
import com.example.engine.CombatState
import com.example.engine.PriorityHolder
import com.example.engine.RoundEngine
import com.example.model.AdventureCatalog
import com.example.model.CardCatalog
import com.example.model.CardType
import com.example.model.ChampionLoadout
import com.example.model.DeckCardEntry
import com.example.model.Keyword
import com.example.model.Region
import com.example.model.RunState
import com.example.model.SpellSpeed
import com.example.model.UnitOnBoard
import com.example.model.isTitanic
import com.example.ui.components.cardPortraitRes
import com.example.ui.components.championPortraitRes
import com.example.ui.components.isFullFrameCardArt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LissandraDeckUnitTest {

    private fun lissandraState(
        playerMana: Int = 10,
        playerMaxMana: Int = 10,
        playerSpellMana: Int = 3,
        playerBoard: List<UnitOnBoard> = emptyList(),
        enemyBoard: List<UnitOnBoard> = emptyList(),
        playerHasAttackToken: Boolean = true
    ): CombatState {
        return testBaseState(
            playerMana = playerMana,
            playerBoard = playerBoard,
            enemyBoard = enemyBoard,
            playerHasAttackToken = playerHasAttackToken
        ).copy(
            championId = "champ_lissandra",
            starLevel = 6,
            playerMaxMana = playerMaxMana,
            playerSpellMana = playerSpellMana
        )
    }

    @Test
    fun `lissandra catalog deck cards portraits and repository level 30 max seeding`() = runBlocking {
        val champ = CardCatalog.getChampion("champ_lissandra")
        assertEquals("Lissandra", champ.name)
        assertEquals(Region.FRELJORD, champ.region)
        assertEquals("card_lissandra", champ.cardId)
        assertEquals(10, champ.baseDeck.size)
        assertEquals(20, champ.baseDeck.sumOf { it.copies })
        assertEquals(6, champ.starPowers.size)
        assertEquals(listOf(1, 2, 3, 4, 5, 6), champ.starPowers.map { it.starLevel })
        assertEquals(
            listOf(
                "Băng Hồn Thức Tỉnh I",
                "Lãnh Chúa Băng Giá",
                "Băng Hồn Thức Tỉnh II",
                "Tuyết Lở Vĩnh Cửu",
                "Năng Lượng Tinh Tú",
                "Quyền Năng Băng Tộc"
            ),
            champ.starPowers.map { it.title }
        )
        assertTrue(champ.constellationNodes.isEmpty())

        val leveledDeck = CardCatalog.applyLevelDeckItems("champ_lissandra", champ.baseDeck, 30)
        assertEquals(champ.baseDeck, leveledDeck)

        val expectedIds = listOf(
            "card_lissandra",
            "card_dong_bang_sieu_toc",
            "card_troll_an_xac",
            "card_co_dien",
            "card_dau_hang_truoc_gia_lanh",
            "card_chon_vui_duoi_bang",
            "card_con_thinh_no_cua_freljord",
            "card_loi_khan_cau_sam_set",
            "card_boadir_hac_bang",
            "card_yeti_vuc_tham"
        )
        assertEquals(expectedIds, champ.baseDeck.map { it.cardId })

        val relatedIds = listOf(
            "card_tuy_tung_dong_bang",
            "card_bang_ve_tuy_tung",
            "card_than_ve_diet_vong",
            "card_lissandra_entomb",
            "card_manh_bang",
            "card_bieu_tuong_bao_to"
        )
        (expectedIds + relatedIds).forEach { id ->
            val card = CardCatalog.findCardOrNull(id)
            assertNotNull("Expected card $id in CardCatalog", card)
            assertNotNull("Expected portrait for $id", cardPortraitRes(id))
            assertTrue("Expected full-frame card art for $id", isFullFrameCardArt(id))
        }
        assertEquals("card_lissandra_entomb", CardCatalog.championSpellIdFor("card_lissandra"))
        assertTrue(
            championPortraitRes("card_lissandra", isLeveledUp = false) !=
                championPortraitRes("card_lissandra", isLeveledUp = true)
        )

        val repo = GameRepository(FakeGameDao())
        repo.ensureSeeded()
        val loadout = repo.championLoadouts.first()["champ_lissandra"]
        assertNotNull(loadout)
        assertTrue(loadout!!.isUnlocked)
        assertEquals(30, loadout.championLevel)
        assertEquals(6, loadout.starLevel)
        assertEquals(3, loadout.unlockedRelicSlots)
        assertEquals(3, loadout.cosmicForgedSlots)
    }

    @Test
    fun `lissandra summon creates frozen thrall at countdown 7 (or 6 with 3-star) and countdown completion summons 8_8 overwhelm`() {
        val lissCard1 = RoundEngine.createHandInstance(CardCatalog.getCard("card_lissandra"))
        val state1Star = lissandraState(playerMana = 5).copy(
            starLevel = 1,
            playerHand = listOf(lissCard1)
        )
        val afterPlay1Star = CombatEngine.playCardFromHand(state1Star, lissCard1.instanceId)
        val thrall1Star = afterPlay1Star.playerBoard.find { it.template.id == "card_tuy_tung_dong_bang" }
        assertNotNull(thrall1Star)
        assertEquals(7, thrall1Star!!.countdownRemaining)

        val lissCard = RoundEngine.createHandInstance(CardCatalog.getCard("card_lissandra"))
        val state = lissandraState(playerMana = 5).copy(playerHand = listOf(lissCard))

        val afterPlay = CombatEngine.playCardFromHand(state, lissCard.instanceId)
        assertTrue(afterPlay.playerBoard.any { it.template.id == "card_lissandra" })
        val thrall = afterPlay.playerBoard.find { it.template.id == "card_tuy_tung_dong_bang" }
        assertNotNull(thrall)
        assertEquals(6, thrall!!.countdownRemaining)

        // Advance 7 rounds to trigger Frozen Thrall countdown completion
        var s = afterPlay.copy(playerBoard = listOf(thrall.copy(countdownRemaining = 1)))
        s = RoundEngine.applyRoundStartHooks(s, isGameStart = false)
        assertFalse(s.playerBoard.any { it.template.id == "card_tuy_tung_dong_bang" })
        val frostguard = s.playerBoard.find { it.template.id == "card_bang_ve_tuy_tung" }
        assertNotNull(frostguard)
        assertEquals(8, frostguard!!.power)
        assertEquals(8, frostguard.health)
        assertTrue(frostguard.keywords.contains(Keyword.OVERWHELM))
        assertEquals(1, s.playerEightPlusSummonedCount)
    }

    @Test
    fun `boadir summons two frozen thralls at countdown 2 without modifying existing thrall`() {
        val existingThrall = UnitOnBoard(
            instanceId = "existing_thrall",
            template = CardCatalog.getCard("card_tuy_tung_dong_bang"),
            ownerIsPlayer = true,
            power = 0,
            health = 0,
            maxHealth = 0,
            keywords = emptySet(),
            countdownRemaining = 7
        )
        val boadirCard = RoundEngine.createHandInstance(CardCatalog.getCard("card_boadir_hac_bang"))
        // Without 3★, existing_thrall stays at 7 while Boadir sets only the 2 newly summoned thralls to 2
        val state1Star = lissandraState(playerMana = 8, playerBoard = listOf(existingThrall))
            .copy(starLevel = 1, playerHand = listOf(boadirCard))

        val afterPlay1Star = CombatEngine.playCardFromHand(state1Star, boadirCard.instanceId)
        val untouched = afterPlay1Star.playerBoard.first { it.instanceId == "existing_thrall" }
        assertEquals(7, untouched.countdownRemaining)
        val newThralls = afterPlay1Star.playerBoard.filter {
            it.template.id == "card_tuy_tung_dong_bang" && it.instanceId != "existing_thrall"
        }
        assertEquals(2, newThralls.size)
        assertTrue(newThralls.all { it.countdownRemaining == 2 })

        // With 3★, summoning 2 landmarks advances existing_thrall twice (7 -> 5) and new thralls still end at 2
        val boadirCard6 = RoundEngine.createHandInstance(CardCatalog.getCard("card_boadir_hac_bang"))
        val state6Star = lissandraState(playerMana = 8, playerBoard = listOf(existingThrall))
            .copy(starLevel = 6, playerHand = listOf(boadirCard6))
        val afterPlay6Star = CombatEngine.playCardFromHand(state6Star, boadirCard6.instanceId)
        assertEquals(5, afterPlay6Star.playerBoard.first { it.instanceId == "existing_thrall" }.countdownRemaining)
    }

    @Test
    fun `lissandra levels up after 2 eight-plus allies, creates watcher, grants nexus tough and creates 0-cost fleeting ice shard`() {
        val lissUnit = UnitOnBoard(
            instanceId = "u_liss",
            template = CardCatalog.getCard("card_lissandra"),
            ownerIsPlayer = true,
            power = 2,
            health = 3,
            maxHealth = 3,
            keywords = setOf(Keyword.TOUGH)
        )
        val eightDrop1 = RoundEngine.createHandInstance(CardCatalog.getCard("card_bang_ve_tuy_tung"))
        val eightDrop2 = RoundEngine.createHandInstance(CardCatalog.getCard("card_bang_ve_tuy_tung"))

        var s = lissandraState(playerMana = 10, playerBoard = listOf(lissUnit))
            .copy(playerHand = listOf(eightDrop1, eightDrop2))

        s = CombatEngine.playCardFromHand(s, eightDrop1.instanceId)
        assertEquals(1, s.playerEightPlusSummonedCount)
        assertFalse(s.playerBoard.first { it.instanceId == "u_liss" }.isLeveledUp)

        s = s.copy(playerMana = 10, priorityHolder = PriorityHolder.PLAYER)
        s = CombatEngine.playCardFromHand(s, eightDrop2.instanceId)
        assertEquals(2, s.playerEightPlusSummonedCount)
        val lv2Liss = s.playerBoard.first { it.instanceId == "u_liss" }
        assertTrue(lv2Liss.isLeveledUp)
        assertEquals(3, lv2Liss.power)
        assertEquals(4, lv2Liss.health)

        val watcherInHand = s.playerHand.find { it.template.id == "card_than_ve_diet_vong" }
        assertNotNull(watcherInHand)
        assertEquals(17, s.effectivePlayCost(watcherInHand!!))

        // Nexus Tough reduces 2 incoming damage to 1 and 1 incoming damage to 0
        val logs = mutableListOf<String>()
        val nexusBefore = s.playerNexusHp
        s = CombatResolutionEngine.dealDamageToPlayerNexus(s, 2, logs)
        assertEquals(nexusBefore - 1, s.playerNexusHp)
        s = CombatResolutionEngine.dealDamageToPlayerNexus(s, 1, logs)
        assertEquals(nexusBefore - 1, s.playerNexusHp)

        // Round start creates 0-cost Fleeting Ice Shard (from Lv2 Lissandra; 2★ also creates non-fleeting Ice Shard)
        val afterRoundStart = RoundEngine.applyRoundStartHooks(s, isGameStart = false)
        val fleetingShard = afterRoundStart.playerHand.find { it.template.id == "card_manh_bang" && it.isFleeting }
        assertNotNull(fleetingShard)
        assertEquals(0, afterRoundStart.effectivePlayCost(fleetingShard!!))
    }

    @Test
    fun `watcher costs 0 at 5 eight-plus summons and obliterates enemy deck leaving 3 non-champions on attack`() {
        val watcherCard = RoundEngine.createHandInstance(CardCatalog.getCard("card_than_ve_diet_vong"))
        val enemyChamp = CardCatalog.getCard("card_fiora")
        val enemyFollower = CardCatalog.getCard("card_cithria")
        val enemyDeck = List(2) { enemyChamp } + List(6) { enemyFollower }

        var s = lissandraState(playerMana = 0)
            .copy(
                playerHand = listOf(watcherCard),
                playerEightPlusSummonedCount = 5,
                enemyDrawPile = enemyDeck,
                hasFiniteEnemyDeck = true
            )

        assertEquals(0, s.effectivePlayCost(watcherCard))
        assertTrue(CombatEngine.canPlayCard(s, watcherCard))

        s = CombatEngine.playCardFromHand(s, watcherCard.instanceId)
        val watcherOnBoard = s.playerBoard.find { it.template.id == "card_than_ve_diet_vong" }
        assertNotNull(watcherOnBoard)
        assertEquals(11, watcherOnBoard!!.power)
        assertEquals(17, watcherOnBoard.health)

        s = s.copy(priorityHolder = PriorityHolder.PLAYER)
        s = CombatEngine.enterAttackDeclaration(s)
        s = CombatEngine.toggleUnitAttack(s, watcherOnBoard.instanceId)
        s = CombatEngine.commitPlayerAttack(s)

        assertEquals(3, s.enemyDrawPile.size)
        assertTrue(s.enemyDrawPile.none { it.isChampion })
        assertTrue(s.hasFiniteEnemyDeck)
    }

    @Test
    fun `ice shard and entomb spells resolve accurately and shuffles lissandra`() {
        val ally = UnitOnBoard(
            instanceId = "u_ally",
            template = CardCatalog.getCard("card_troll_an_xac"),
            ownerIsPlayer = true,
            power = 3,
            health = 4,
            maxHealth = 4,
            keywords = emptySet()
        )
        val enemy = UnitOnBoard(
            instanceId = "e_enemy",
            template = CardCatalog.getCard("card_cithria"),
            ownerIsPlayer = false,
            power = 2,
            health = 2,
            maxHealth = 2,
            keywords = emptySet()
        )
        val landmark = UnitOnBoard(
            instanceId = "u_lm",
            template = CardCatalog.getCard("card_tuy_tung_dong_bang"),
            ownerIsPlayer = true,
            power = 0,
            health = 0,
            maxHealth = 0,
            keywords = emptySet(),
            countdownRemaining = 5
        )
        val iceShard = RoundEngine.createHandInstance(CardCatalog.getCard("card_manh_bang"))
        val entomb = RoundEngine.createHandInstance(CardCatalog.getCard("card_lissandra_entomb"))

        var s = lissandraState(
            playerMana = 10,
            playerBoard = listOf(ally, landmark),
            enemyBoard = listOf(enemy)
        ).copy(playerHand = listOf(iceShard, entomb))

        assertEquals(SpellSpeed.FAST, iceShard.template.spellSpeed)
        s = CombatEngine.playCardFromHand(s, iceShard.instanceId)
        s = CombatEngine.resolveSpellStack(s)

        assertEquals(29, s.playerNexusHp)
        assertEquals(19, s.enemyNexusHp)
        assertEquals(3, s.playerBoard.first { it.instanceId == "u_ally" }.health)
        assertEquals(1, s.enemyBoard.first { it.instanceId == "e_enemy" }.health)
        assertTrue(s.playerBoard.any { it.instanceId == "u_lm" })

        s = s.copy(priorityHolder = PriorityHolder.PLAYER, phase = CombatPhase.MAIN_ACTION_PHASE)
        s = CombatEngine.playCardFromHand(s, entomb.instanceId, targetUnitId = "e_enemy")
        s = CombatEngine.resolveSpellStack(s)

        assertTrue(s.enemyBoard.none { it.instanceId == "e_enemy" })
        assertTrue(s.playerDrawPile.any { it.template.id == "card_lissandra" })
    }

    @Test
    fun `behold 8+ cards, abyssal yeti frostbite agitated, and rage of freljord block restriction work`() {
        val trollCard = RoundEngine.createHandInstance(CardCatalog.getCard("card_troll_an_xac"))
        val coDienUnit = UnitOnBoard(
            instanceId = "u_codien",
            template = CardCatalog.getCard("card_co_dien"),
            ownerIsPlayer = true,
            power = 0,
            health = 3,
            maxHealth = 3,
            keywords = emptySet()
        )
        val eightDropInHand = RoundEngine.createHandInstance(CardCatalog.getCard("card_bang_ve_tuy_tung"))
        var s = lissandraState(playerMana = 4, playerBoard = listOf(coDienUnit))
            .copy(playerHand = listOf(trollCard, eightDropInHand))

        s = CombatEngine.playCardFromHand(s, trollCard.instanceId)
        val trollOnBoard = s.playerBoard.first { it.template.id == "card_troll_an_xac" }
        assertEquals(3, trollOnBoard.power)

        val afterRound = RoundEngine.applyRoundStartHooks(s.copy(playerMana = 3), isGameStart = false)
        assertEquals(4, afterRound.playerMana)

        // Abyssal Yeti: frostbites enemy and grants AGITATED if enemy HP < Yeti HP (3)
        val weakEnemy = UnitOnBoard(
            instanceId = "e_weak",
            template = CardCatalog.getCard("card_cithria"),
            ownerIsPlayer = false,
            power = 2,
            health = 2,
            maxHealth = 2,
            keywords = emptySet()
        )
        val yetiCard = RoundEngine.createHandInstance(CardCatalog.getCard("card_yeti_vuc_tham"))
        var yetiState = lissandraState(playerMana = 5, enemyBoard = listOf(weakEnemy))
            .copy(playerHand = listOf(yetiCard))
        yetiState = CombatEngine.playCardFromHand(yetiState, yetiCard.instanceId, targetUnitId = "e_weak")
        val targetAfterYeti = yetiState.enemyBoard.first { it.instanceId == "e_weak" }
        assertEquals(0, targetAfterYeti.effectivePower)
        assertTrue(targetAfterYeti.keywords.contains(Keyword.AGITATED))

        // Rage of Freljord prevents <= 3 power enemies from blocking when player attacks
        val rageUnit = UnitOnBoard(
            instanceId = "u_rage",
            template = CardCatalog.getCard("card_con_thinh_no_cua_freljord"),
            ownerIsPlayer = true,
            power = 8,
            health = 8,
            maxHealth = 8,
            keywords = setOf(Keyword.OVERWHELM)
        )
        val threePowerBlocker = UnitOnBoard(
            instanceId = "e_small",
            template = CardCatalog.getCard("card_vanguard_defender"),
            ownerIsPlayer = false,
            power = 3,
            health = 3,
            maxHealth = 3,
            keywords = emptySet()
        )
        var combatState = lissandraState(
            playerBoard = listOf(rageUnit),
            enemyBoard = listOf(threePowerBlocker)
        )
        combatState = CombatEngine.enterAttackDeclaration(combatState)
        combatState = CombatEngine.toggleUnitAttack(combatState, "u_rage")
        combatState = CombatEngine.commitPlayerAttack(combatState)
        combatState = CombatEngine.resolveSpellStack(combatState)
        if (combatState.phase == CombatPhase.COMBAT_DECLARE_BLOCK_PHASE && combatState.priorityHolder == PriorityHolder.ENEMY) {
            combatState = com.example.engine.EnemyAIController.executeTurn(combatState)
        }
        assertFalse(combatState.blockPairings.containsValue("e_small"))
    }

    @Test
    fun `lissandra 1-star, 2-star, 3-star and 5-star game start and round start powers work`() {
        val adv = AdventureCatalog.getAdventure("adv_demacia_outskirts")
        val node = adv.mapNodes.first { it.id == "d_fight_1a" }
        val baseRun = RunState(
            runId = "run_liss",
            adventureId = adv.id,
            championId = "champ_lissandra",
            currentNodeId = node.id,
            completedNodeIds = emptyList(),
            currentNexusHp = 30,
            maxNexusHp = 30,
            gold = 0,
            rerollsRemaining = 2,
            revivesRemaining = 1,
            activePowerIds = emptyList(),
            runDeck = listOf(
                DeckCardEntry("card_lissandra", 2),
                DeckCardEntry("card_con_thinh_no_cua_freljord", 6)
            )
        )

        // 1★: +0 starting mana (1 mana), Game Start summons 1 Frozen Thrall (countdown 9)
        val encounter1 = CombatEngine.createEncounter(
            baseRun,
            ChampionLoadout("champ_lissandra", true, starLevel = 1, championLevel = 30),
            adv,
            node
        )
        assertEquals(1, encounter1.playerMaxMana)
        val thralls1 = encounter1.playerBoard.filter { it.template.id == "card_tuy_tung_dong_bang" }
        assertEquals(1, thralls1.size)
        assertEquals(9, thralls1.single().countdownRemaining)
        assertFalse(encounter1.playerHand.any { it.template.id == "card_manh_bang" })

        // 2★: +1 starting mana (2 mana), Round Start creates Ice Shard when Thrall or 8+ ally present
        val encounter2 = CombatEngine.createEncounter(
            baseRun,
            ChampionLoadout("champ_lissandra", true, starLevel = 2, championLevel = 30),
            adv,
            node
        )
        assertEquals(2, encounter2.playerMaxMana)
        assertEquals(1, encounter2.playerHand.count { it.template.id == "card_manh_bang" })
        // Next Round Start discounts existing Ice Shard by 1 (3 -> 2 -> 1 -> 0) instead of creating duplicate
        val afterR2 = RoundEngine.applyRoundStartHooks(encounter2.copy(round = 2), isGameStart = false)
        val shards2 = afterR2.playerHand.filter { it.template.id == "card_manh_bang" }
        assertEquals(1, shards2.size)
        assertEquals(2, shards2.single().effectiveCost)

        // 2★ does NOT create Ice Shard if neither Thrall nor 8+ ally is on board or in hand
        val empty2StarState = lissandraState(playerMana = 2).copy(
            starLevel = 2,
            round = 2,
            playerHand = listOf(RoundEngine.createHandInstance(CardCatalog.getCard("card_troll_an_xac")))
        )
        val afterEmptyR2 = RoundEngine.applyRoundStartHooks(empty2StarState, isGameStart = false)
        assertFalse(afterEmptyR2.playerHand.any { it.template.id == "card_manh_bang" })

        // 3★: Game Start summons 2 Frozen Thralls (countdown 7 & 8 because landmark summons trigger 3★),
        // and 5★ grants +2 starting mana (total 3 mana)
        val encounter5 = CombatEngine.createEncounter(
            baseRun,
            ChampionLoadout("champ_lissandra", true, starLevel = 5, championLevel = 30),
            adv,
            node
        )
        assertEquals(3, encounter5.playerMaxMana)
        val thralls5 = encounter5.playerBoard.filter { it.template.id == "card_tuy_tung_dong_bang" }
        assertEquals(2, thralls5.size)
        assertEquals(listOf(7, 8), thralls5.map { it.countdownRemaining }.sorted())
    }

    @Test
    fun `lissandra 3-star unlimited trigger advances landmarks and discounts most expensive card on frostbite or landmark summon`() {
        val thrallA = UnitOnBoard(
            instanceId = "u_thrall_a",
            template = CardCatalog.getCard("card_tuy_tung_dong_bang"),
            ownerIsPlayer = true,
            power = 0,
            health = 0,
            maxHealth = 0,
            keywords = emptySet(),
            countdownRemaining = 5
        )
        val thrallB = UnitOnBoard(
            instanceId = "u_thrall_b",
            template = CardCatalog.getCard("card_tuy_tung_dong_bang"),
            ownerIsPlayer = true,
            power = 0,
            health = 0,
            maxHealth = 0,
            keywords = emptySet(),
            countdownRemaining = 1
        )
        val enemy1 = UnitOnBoard("e1", CardCatalog.getCard("card_cithria"), false, 2, 2, 2, emptySet())
        val enemy2 = UnitOnBoard("e2", CardCatalog.getCard("card_badgerbear"), false, 4, 4, 4, emptySet())

        val expensive8Drop = RoundEngine.createHandInstance(CardCatalog.getCard("card_con_thinh_no_cua_freljord"))
        val frostSpell1 = RoundEngine.createHandInstance(CardCatalog.getCard("card_dong_bang_sieu_toc"))
        val frostSpell2 = RoundEngine.createHandInstance(CardCatalog.getCard("card_dong_bang_sieu_toc"))
        val thrallInHand = RoundEngine.createHandInstance(CardCatalog.getCard("card_tuy_tung_dong_bang"))

        var s = lissandraState(
            playerMana = 10,
            playerBoard = listOf(thrallA, thrallB),
            enemyBoard = listOf(enemy1, enemy2)
        ).copy(
            starLevel = 3,
            playerHand = listOf(expensive8Drop, frostSpell1, frostSpell2, thrallInHand)
        )

        // Trigger 1: Frostbite enemy1 -> thrallA (5->4), thrallB (1->0 hatches 8|8 Overwhelm!), expensive card (8->7)
        s = CombatEngine.playCardFromHand(s, frostSpell1.instanceId, targetUnitId = "e1")
        assertEquals(4, s.playerBoard.first { it.instanceId == "u_thrall_a" }.countdownRemaining)
        assertFalse(s.playerBoard.any { it.instanceId == "u_thrall_b" })
        assertTrue(s.playerBoard.any { it.template.id == "card_bang_ve_tuy_tung" })
        assertEquals(7, s.playerHand.first { it.instanceId == expensive8Drop.instanceId }.effectiveCost)

        // Trigger 2 (same round - unlimited!): Frostbite enemy2 -> thrallA (4->3), expensive card (7->6)
        s = CombatEngine.playCardFromHand(s, frostSpell2.instanceId, targetUnitId = "e2")
        assertEquals(3, s.playerBoard.first { it.instanceId == "u_thrall_a" }.countdownRemaining)
        assertEquals(6, s.playerHand.first { it.instanceId == expensive8Drop.instanceId }.effectiveCost)

        // Trigger 3 (same round - landmark summon): Play thrallInHand -> both landmarks advance (3->2, 9->8) and expensive card (6->5)
        s = CombatEngine.playCardFromHand(s, thrallInHand.instanceId)
        assertEquals(2, s.playerBoard.first { it.instanceId == "u_thrall_a" }.countdownRemaining)
        val summonedThrall = s.playerBoard.first { it.template.id == "card_tuy_tung_dong_bang" && it.instanceId != "u_thrall_a" }
        assertEquals(8, summonedThrall.countdownRemaining)
        assertEquals(5, s.playerHand.first { it.instanceId == expensive8Drop.instanceId }.effectiveCost)
    }

    @Test
    fun `lissandra 4-star refills 1 spell mana on any spell and heals nexus 1 hp on ice shard`() {
        val iceShard = RoundEngine.createHandInstance(CardCatalog.getCard("card_manh_bang"))
        val frostSpell = RoundEngine.createHandInstance(CardCatalog.getCard("card_dong_bang_sieu_toc"))
        val lissLv2 = UnitOnBoard(
            instanceId = "u_liss2",
            template = CardCatalog.getCard("card_lissandra"),
            ownerIsPlayer = true,
            power = 3,
            health = 4,
            maxHealth = 4,
            keywords = setOf(Keyword.TOUGH),
            isLeveledUp = true
        )

        var s = lissandraState(
            playerMana = 4,
            playerSpellMana = 3,
            playerBoard = listOf(lissLv2)
        ).copy(
            starLevel = 4,
            playerNexusHp = 25,
            playerMaxHp = 30,
            playerHand = listOf(iceShard, frostSpell)
        )

        // Cast Ice Shard (cost 3 spell mana -> 0, 4★ refills +1 -> 1; heals Nexus 25 -> 26; Lv2 Nexus Tough negates 1 self dmg -> stays 26)
        s = CombatEngine.playCardFromHand(s, iceShard.instanceId)
        s = CombatEngine.resolveSpellStack(s)
        assertEquals(1, s.playerSpellMana)
        assertEquals(26, s.playerNexusHp)

        // Cast non-Ice-Shard spell (Burst cost 3: uses 1 spell mana + 2 regular mana, then 4★ refills +1 spell mana; Nexus HP unchanged)
        s = s.copy(priorityHolder = PriorityHolder.PLAYER, phase = CombatPhase.MAIN_ACTION_PHASE)
        s = CombatEngine.playCardFromHand(s, frostSpell.instanceId)
        assertEquals(1, s.playerSpellMana)
        assertEquals(26, s.playerNexusHp)
    }

    @Test
    fun `lissandra 6-star grants tough then +2_+2 up to 2x per round per unit and creates watcher on round 5`() {
        val ally = UnitOnBoard(
            instanceId = "u_ally",
            template = CardCatalog.getCard("card_bang_ve_tuy_tung"),
            ownerIsPlayer = true,
            power = 8,
            health = 8,
            maxHealth = 8,
            keywords = setOf(Keyword.OVERWHELM)
        )
        var s = lissandraState(playerBoard = listOf(ally)).copy(starLevel = 6, round = 1)
        val logs = mutableListOf<String>()

        // Round 1, Hit 1: no Tough -> takes 1 dmg (8->7), gains Keyword.TOUGH
        s = CombatResolutionEngine.damageUnit(s, "u_ally", isEnemy = false, damage = 1, logs = logs)
        var live = s.playerBoard.single()
        assertTrue(live.keywords.contains(Keyword.TOUGH))
        assertEquals(8, live.power)
        assertEquals(7, live.health)
        assertEquals(1, live.surviveDamageTriggersThisRound)

        // Round 1, Hit 2: already Tough -> takes 2 raw dmg (Tough -> 1 actual, 7->6), gains +2|+2 -> 10|8 (max 10)
        s = CombatResolutionEngine.damageUnit(s, "u_ally", isEnemy = false, damage = 2, logs = logs)
        live = s.playerBoard.single()
        assertEquals(10, live.power)
        assertEquals(8, live.health)
        assertEquals(10, live.maxHealth)
        assertEquals(2, live.surviveDamageTriggersThisRound)

        // Round 1, Hit 3: already triggered 2x this round -> takes 2 raw dmg (1 actual, 8->7), NO stat gain
        s = CombatResolutionEngine.damageUnit(s, "u_ally", isEnemy = false, damage = 2, logs = logs)
        live = s.playerBoard.single()
        assertEquals(10, live.power)
        assertEquals(7, live.health)
        assertEquals(2, live.surviveDamageTriggersThisRound)

        // Advance rounds to Round 5: triggers reset per round, and Round 5 creates Watcher
        s = RoundEngine.advanceToNextRound(s.copy(round = 4), logs)
        assertEquals(5, s.round)
        live = s.playerBoard.single()
        assertEquals(0, live.surviveDamageTriggersThisRound)
        assertTrue(s.playerHand.any { it.template.id == "card_than_ve_diet_vong" })

        // New round: already has Tough -> 2 surviving hits grant +2|+2 each (+4|+4 total: 10 -> 14 power)
        s = CombatResolutionEngine.damageUnit(s, "u_ally", isEnemy = false, damage = 2, logs = logs)
        s = CombatResolutionEngine.damageUnit(s, "u_ally", isEnemy = false, damage = 2, logs = logs)
        live = s.playerBoard.single()
        assertEquals(14, live.power)
        assertEquals(2, live.surviveDamageTriggersThisRound)
    }

    @Test
    fun `invocation of thunder summons and stacks sigil of the storm and titanic rules discount and obliterate sigils`() {
        val sigilTmpl = CardCatalog.getCard("card_bieu_tuong_bao_to")
        assertEquals(CardType.LANDMARK, sigilTmpl.type)
        assertEquals(1, sigilTmpl.cost)
        assertEquals(0, sigilTmpl.countdownRounds)

        val invocation1 = RoundEngine.createHandInstance(CardCatalog.getCard("card_loi_khan_cau_sam_set"))
        val invocation2 = RoundEngine.createHandInstance(CardCatalog.getCard("card_loi_khan_cau_sam_set"))
        val eightCostUnit = RoundEngine.createHandInstance(CardCatalog.getCard("card_boadir_hac_bang")) // 8 cost, 8|8
        val tryndamere8Cost = RoundEngine.createHandInstance(CardCatalog.getCard("card_tryndamere")) // 8 cost, 8|4
        val lowCost8Pow = RoundEngine.createHandInstance(CardCatalog.getCard("card_cithria")).copy(bonusPower = 6) // cost 1, 8|2 -> Titanic
        val lowCost8Hp = RoundEngine.createHandInstance(CardCatalog.getCard("card_cithria")).copy(bonusHealth = 6) // cost 1, 2|8 -> Titanic
        val nonTitanic = RoundEngine.createHandInstance(CardCatalog.getCard("card_yeti_vuc_tham")) // cost 3, 3|3 -> NOT Titanic
        val spell3Cost = RoundEngine.createHandInstance(CardCatalog.getCard("card_dong_bang_sieu_toc")) // spell -> NOT Titanic

        assertTrue(eightCostUnit.isTitanic())
        assertTrue(tryndamere8Cost.isTitanic())
        assertTrue(lowCost8Pow.isTitanic())
        assertTrue(lowCost8Hp.isTitanic())
        assertFalse(nonTitanic.isTitanic())
        assertFalse(spell3Cost.isTitanic())

        // Cast Lời Khấn Cầu Sấm Sét twice -> draws 2 cards, stacks 1 Sigil slot to x2, and advances ally landmark 2x under Lissandra 3★
        val existingThrall = UnitOnBoard(
            instanceId = "u_thrall",
            template = CardCatalog.getCard("card_tuy_tung_dong_bang"),
            ownerIsPlayer = true,
            power = 0,
            health = 0,
            maxHealth = 0,
            keywords = emptySet(),
            countdownRemaining = 5
        )
        val fillerUnits = List(4) { idx ->
            UnitOnBoard(
                instanceId = "u_fill_$idx",
                template = CardCatalog.getCard("card_cithria"),
                ownerIsPlayer = true,
                power = 2,
                health = 2,
                maxHealth = 2,
                keywords = emptySet()
            )
        }
        val deckCards = listOf(
            RoundEngine.createHandInstance(CardCatalog.getCard("card_cithria")),
            RoundEngine.createHandInstance(CardCatalog.getCard("card_cithria"))
        )

        var s = lissandraState(
            playerMana = 10,
            playerBoard = listOf(existingThrall) + fillerUnits // 5 slots used
        ).copy(
            starLevel = 3,
            playerHand = listOf(invocation1, invocation2, eightCostUnit, lowCost8Pow, lowCost8Hp, nonTitanic, spell3Cost),
            playerDrawPile = deckCards
        )

        // 1st cast: board becomes 6/6 with 1 Sigil (sigilStacks = 1)
        s = CombatEngine.playCardFromHand(s, invocation1.instanceId)
        s = CombatEngine.resolveSpellStack(s)
        assertEquals(6, s.playerBoard.size)
        var sigils = s.playerBoard.filter { it.template.id == "card_bieu_tuong_bao_to" }
        assertEquals(1, sigils.size)
        assertEquals(1, sigils.single().sigilStacks)

        // 2nd cast even with full 6/6 board: stacks onto existing Sigil (sigilStacks = 2), board stays 6/6, thrall advanced twice (5 -> 3)
        s = s.copy(priorityHolder = PriorityHolder.PLAYER, phase = CombatPhase.MAIN_ACTION_PHASE)
        s = CombatEngine.playCardFromHand(s, invocation2.instanceId)
        s = CombatEngine.resolveSpellStack(s)
        assertEquals(6, s.playerBoard.size)
        sigils = s.playerBoard.filter { it.template.id == "card_bieu_tuong_bao_to" }
        assertEquals(1, sigils.size)
        assertEquals(2, sigils.single().sigilStacks)
        assertEquals(3, s.playerBoard.first { it.instanceId == "u_thrall" }.countdownRemaining)

        // Cost discounts: under 3★, two Sigil summons discounted eightCostUnit in hand (8 -> 6) PLUS Sigil x2 (-2) = 4
        val liveEightCostUnit = s.playerHand.first { it.instanceId == eightCostUnit.instanceId }
        assertEquals(6, liveEightCostUnit.effectiveCost)
        assertEquals(4, s.effectivePlayCost(liveEightCostUnit))
        assertEquals(0, s.effectivePlayCost(lowCost8Pow))
        assertEquals(0, s.effectivePlayCost(lowCost8Hp))
        assertEquals(3, s.effectivePlayCost(nonTitanic))
        assertEquals(3, s.effectivePlayCost(spell3Cost))

        // Board is 6/6 (with Sigil): non-Titanic CANNOT be played, Titanic CAN be played (destroys Sigil freeing 1 slot)
        s = s.copy(priorityHolder = PriorityHolder.PLAYER, phase = CombatPhase.MAIN_ACTION_PHASE)
        assertFalse(CombatEngine.canPlayCard(s, nonTitanic))
        assertTrue(CombatEngine.canPlayCard(s, liveEightCostUnit))

        // Play Boadir (cost 4 after 3★ + Sigil x2) on 6/6 board -> Sigil obliterated, Boadir summoned, board remains 6/6
        val manaBeforePlay = s.playerMana
        s = CombatEngine.playCardFromHand(s, liveEightCostUnit.instanceId)
        assertEquals(manaBeforePlay - 4, s.playerMana)
        assertTrue(s.playerBoard.none { it.template.id == "card_bieu_tuong_bao_to" })
        assertTrue(s.playerBoard.any { it.template.id == "card_boadir_hac_bang" })
        assertEquals(6, s.playerBoard.size)

        // After Sigil is obliterated, remaining Titanic cost returns to normal (8 cost for Tryndamere)
        assertEquals(8, s.effectivePlayCost(tryndamere8Cost))
    }

    @Test
    fun `dynamic state buffs reaching 8 power or health count as titanic for sigil discount and obliteration`() {
        assertEquals("Khổng Lồ", com.example.model.StateCondition.TITANIC.defaultDisplayName)

        val sigilOnBoard = UnitOnBoard(
            instanceId = "u_sigil",
            template = CardCatalog.getCard("card_bieu_tuong_bao_to"),
            ownerIsPlayer = true,
            power = 0,
            health = 0,
            maxHealth = 0,
            keywords = emptySet(),
            sigilStacks = 1
        )
        val mistCard = RoundEngine.createHandInstance(CardCatalog.getCard("card_encroaching_mist")) // 1 cost 1|1
        val mistWithItemCost = mistCard.copy(effectiveCost = 3)
        val baseState = lissandraState(
            playerMana = 5,
            playerBoard = listOf(sigilOnBoard)
        ).copy(
            playerHand = listOf(mistWithItemCost),
            playerMistStatBonus = 7 // 1|1 + 7|+7 = 8|8 -> Titanic!
        )

        assertTrue(baseState.isTitanicInHand(mistWithItemCost))
        assertEquals(2, baseState.effectivePlayCost(mistWithItemCost))

        val afterPlay = CombatEngine.playCardFromHand(baseState, mistWithItemCost.instanceId)
        assertTrue(afterPlay.playerBoard.none { it.template.id == "card_bieu_tuong_bao_to" })
        assertTrue(afterPlay.playerBoard.any { it.template.id == "card_encroaching_mist" && it.power >= 8 && it.health >= 8 })
    }
}
