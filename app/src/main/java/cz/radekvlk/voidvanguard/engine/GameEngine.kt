package cz.radekvlk.voidvanguard.engine

import cz.radekvlk.voidvanguard.model.GameMode
import cz.radekvlk.voidvanguard.model.GamePhase
import cz.radekvlk.voidvanguard.model.HudSnapshot
import cz.radekvlk.voidvanguard.model.PlayerProfile
import cz.radekvlk.voidvanguard.model.WeaponType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

class GameEngine(
    private val rng: Random = Random.Default
) {
    var phase: GamePhase = GamePhase.TITLE
        private set
    var mode: GameMode = GameMode.CAMPAIGN
        private set
    var profile: PlayerProfile = PlayerProfile()
        private set

    val player = PlayerShip()
    val enemies = mutableListOf<Enemy>()
    val projectiles = mutableListOf<Projectile>()
    val bunkers = mutableListOf<Bunker>()
    val powerUps = mutableListOf<PowerUp>()
    val particles = mutableListOf<Particle>()
    val shockwaves = mutableListOf<Shockwave>()
    val floatingTexts = mutableListOf<FloatingText>()
    val explosions = mutableListOf<PixelExplosion>()

    var boss: Boss? = null
        private set
    var ufo: Ufo? = null
        private set

    var sector: Int = 1
        private set
    var sectorName: String = WaveDirector.sectorFor(1).name
        private set
    var waveInSector: Int = 1
        private set
    var totalWave: Int = 1
        private set
    var score: Int = 0
        private set
    var bestScoreAtRunStart: Int = 0
        private set
    var runStarCores: Int = 0
        private set
    var combo: Int = 1
        private set
    var comboTimer: Float = 0f
        private set

    var shakeTrauma: Float = 0f
        private set
    var bannerText: String = ""
        private set
    var bannerTimer: Float = 0f
        private set
    var marchAnimFrame: Int = 0
        private set
    var elapsedTime: Float = 0f
        private set

    private var entityIdSeq = 100
    private var formationDir = 1f
    private var baseMarchSpeed = 48f
    private var initialEnemyCount = 1
    private var enemyFireTimer = 1.1f
    private var enemyFireInterval = 1.1f
    private var diveTimer = 4.5f
    private var diveInterval = 4.5f
    private var ufoSpawnTimer = 15f
    private var beatTimer = 0.65f
    private var beatStep = 0
    private var hitStopTimer = 0f
    private var waveTransitionTimer = 0f
    private var pendingNextWave = false
    private var pendingEnemiesToAdd = mutableListOf<Enemy>()
    private var pendingClearEnemyProjectiles = false
    private var pendingClearLowerEnemyProjectiles = false
    private var pendingClearBossDrones = false
    private var classicShotsFired = 0
    private var bonusLifeAwarded = false
    private var plungerColumnCursor = 0
    private var campaignVictoryShown = false
    val hasClearedCampaign: Boolean get() = campaignVictoryShown

    private val soundQueue = ArrayDeque<SoundEvent>(32)
    private val hapticQueue = ArrayDeque<HapticEvent>(16)

    fun startRun(
        selectedMode: GameMode,
        startSector: Int,
        playerProfile: PlayerProfile,
        bestScoreOverride: Int? = null
    ) {
        profile = playerProfile
        mode = selectedMode
        sector = if (selectedMode == GameMode.CAMPAIGN) startSector.coerceIn(1, 999) else 1
        waveInSector = 1
        totalWave = 1
        score = 0
        bestScoreAtRunStart = bestScoreOverride ?: when (selectedMode) {
            GameMode.CLASSIC_1978 -> playerProfile.classicBestScore
            GameMode.CAMPAIGN -> playerProfile.campaignBestScore
            GameMode.ENDLESS -> playerProfile.endlessBestScore
        }
        runStarCores = 0
        combo = 1
        comboTimer = 0f
        shakeTrauma = 0f
        hitStopTimer = 0f
        elapsedTime = 0f
        pendingNextWave = false
        waveTransitionTimer = 0f
        pendingEnemiesToAdd.clear()
        pendingClearEnemyProjectiles = false
        pendingClearLowerEnemyProjectiles = false
        pendingClearBossDrones = false
        classicShotsFired = 0
        bonusLifeAwarded = false
        plungerColumnCursor = 0
        campaignVictoryShown = (selectedMode == GameMode.CAMPAIGN && startSector > 5)
        beatStep = 0
        marchAnimFrame = 0

        enemies.clear()
        projectiles.clear()
        powerUps.clear()
        particles.clear()
        shockwaves.clear()
        floatingTexts.clear()
        explosions.clear()
        boss = null
        ufo = null
        soundQueue.clear()
        hapticQueue.clear()
        emitSound(SoundEvent.UFO_LOOP_STOP)

        val isClassic = selectedMode == GameMode.CLASSIC_1978
        val baseLives = if (isClassic) {
            3 + playerProfile.difficulty.bonusLives
        } else {
            3 + playerProfile.selectedChassis.bonusLives +
                playerProfile.upgrades.bonusLives() + playerProfile.difficulty.bonusLives
        }
        player.apply {
            x = WorldCoords.WORLD_W * 0.5f
            vx = 0f
            chassis = playerProfile.selectedChassis
            lives = baseLives
            maxLives = if (isClassic) 6 else baseLives + 1
            weapon = WeaponType.TWIN_PLASMA
            weaponTimer = 0f
            wingmanTimer = 0f
            fireCooldown = 0f
            dashCooldownMax = (2.6f * chassis.dashCooldownMultiplier * playerProfile.upgrades.dashCooldownMultiplier())
                .coerceAtLeast(1.1f)
            dashCooldown = 0f
            dashActiveTimer = 0f
            invulnTimer = if (isClassic) 0.8f else 1.2f
            empCharge = if (isClassic) 0f else 0.30f
            lastMoveSign = 1f
            muzzleFlashTimer = 0f
            afterimages.clear()
        }

        rebuildBunkers()
        spawnCurrentWave()
        phase = GamePhase.PLAYING
    }

    fun updateProfile(updated: PlayerProfile) {
        profile = updated
        player.dashCooldownMax = (2.6f * player.chassis.dashCooldownMultiplier * updated.upgrades.dashCooldownMultiplier())
            .coerceAtLeast(1.1f)
    }

    fun setPaused(paused: Boolean) {
        if (paused && phase == GamePhase.PLAYING) {
            phase = GamePhase.PAUSED
            if (ufo != null) emitSound(SoundEvent.UFO_LOOP_STOP)
        } else if (!paused && phase == GamePhase.PAUSED) {
            phase = GamePhase.PLAYING
            if (ufo != null) emitSound(SoundEvent.UFO_LOOP_START)
        }
    }

    fun advanceAfterSectorClear() {
        if (phase != GamePhase.SECTOR_CLEAR) return
        sector += 1
        waveInSector = 1
        totalWave += 1
        repairBunkersBetweenSectors()
        spawnCurrentWave()
        phase = GamePhase.PLAYING
    }

    fun continueIntoEndlessFromVictory() {
        if (phase != GamePhase.VICTORY) return
        // Campaign victory already banked runStarCores via onRunEnded; reset so subsequent Game Over
        // only banks cores earned from Level 6+ without double-counting.
        runStarCores = 0
        sector += 1
        waveInSector = 1
        totalWave += 1
        repairBunkersBetweenSectors()
        spawnCurrentWave()
        phase = GamePhase.PLAYING
    }

    fun drainSoundEvents(): List<SoundEvent> {
        if (soundQueue.isEmpty()) return emptyList()
        val list = ArrayList<SoundEvent>(soundQueue.size)
        while (soundQueue.isNotEmpty()) {
            list.add(soundQueue.removeFirst())
        }
        return list
    }

    fun drainHapticEvents(): List<HapticEvent> {
        if (hapticQueue.isEmpty()) return emptyList()
        val list = ArrayList<HapticEvent>(hapticQueue.size)
        while (hapticQueue.isNotEmpty()) {
            list.add(hapticQueue.removeFirst())
        }
        return list
    }

    fun snapshotHud(): HudSnapshot {
        val activeBoss = boss
        return HudSnapshot(
            phase = phase,
            mode = mode,
            difficulty = profile.difficulty,
            sector = sector,
            sectorName = sectorName,
            waveInSector = waveInSector,
            wavesPerLevel = WaveDirector.WAVES_PER_LEVEL,
            totalWave = totalWave,
            score = score,
            bestScore = maxOf(bestScoreAtRunStart, score),
            runStarCores = runStarCores,
            lives = player.lives,
            maxLives = player.maxLives,
            combo = combo,
            comboTimerFraction = (comboTimer / COMBO_WINDOW_SEC).coerceIn(0f, 1f),
            empCharge = player.empCharge.coerceIn(0f, 1f),
            dashCooldownFraction = if (player.dashCooldownMax > 0f) {
                (player.dashCooldown / player.dashCooldownMax).coerceIn(0f, 1f)
            } else {
                0f
            },
            activeWeapon = player.weapon,
            weaponTimerFraction = if (player.weapon == WeaponType.TWIN_PLASMA) {
                0f
            } else {
                val maxDur = (player.weaponMaxDuration * profile.difficulty.weaponDurationMult).coerceAtLeast(1f)
                (player.weaponTimer / maxDur).coerceIn(0f, 1f)
            },
            wingmanActive = player.wingmanTimer > 0f,
            bossActive = activeBoss != null,
            bossName = activeBoss?.name ?: "",
            bossHpFraction = activeBoss?.hpFraction ?: 0f,
            bossPhase = activeBoss?.phase ?: 1,
            bossShieldActive = activeBoss?.hasActiveTurretShield ?: false,
            bossAliveTurrets = activeBoss?.turrets?.count { it.isAlive } ?: 0,
            bossTotalTurrets = activeBoss?.turrets?.size ?: 0,
            enemiesRemaining = enemies.size + if (activeBoss != null) 1 else 0,
            autoFireEnabled = profile.autoFireEnabled,
            bannerText = if (bannerTimer > 0f) bannerText else "",
            bossWeaponSummary = activeBoss?.let {
                if (it.activeStanceLabel.isNotEmpty()) it.activeStanceLabel else it.weaponTag
            } ?: ""
        )
    }

    fun step(rawDt: Float, input: PlayerInput) {
        val dt = rawDt.coerceIn(0f, 0.05f)
        if (dt <= 0f || phase != GamePhase.PLAYING) return

        elapsedTime += dt
        shakeTrauma = (shakeTrauma - dt * 1.9f).coerceAtLeast(0f)
        if (bannerTimer > 0f) bannerTimer = (bannerTimer - dt).coerceAtLeast(0f)

        updateEffects(dt)

        if (hitStopTimer > 0f) {
            hitStopTimer = (hitStopTimer - dt).coerceAtLeast(0f)
            return
        }

        updatePlayer(dt, input)

        if (pendingNextWave) {
            waveTransitionTimer -= dt
            if (waveTransitionTimer <= 0f) {
                pendingNextWave = false
                advanceWaveInternal()
            }
            return
        }

        updateUfo(dt)
        updateEnemies(dt)
        updateBoss(dt)
        updateProjectiles(dt)
        flushDeferredMutations()
        updatePowerUps(dt)
        checkWaveCompletion()
    }

    private fun rebuildBunkers() {
        bunkers.clear()
        val positions = listOf(185f, 395f, 605f, 815f)
        if (mode == GameMode.CLASSIC_1978) {
            for (bx in positions) {
                bunkers += Bunker(
                    centerX = bx,
                    centerY = WorldCoords.BUNKER_Y,
                    cols = 20,
                    rows = 13,
                    cellSize = 5.8f,
                    maxCellHp = 1
                )
            }
            return
        }
        val cellHp = 2 + if (profile.upgrades.bunkerArmor >= 3) 1 else 0
        for (bx in positions) {
            bunkers += Bunker(
                centerX = bx,
                centerY = WorldCoords.BUNKER_Y,
                maxCellHp = cellHp
            )
        }
    }

    private fun repairBunkersBetweenSectors() {
        val repair = (0.45f * profile.upgrades.bunkerRepairMultiplier()).coerceAtMost(0.95f)
        for (b in bunkers) {
            b.repairFraction(repair)
        }
    }

    private fun spawnCurrentWave() {
        val spawn = WaveDirector.buildWave(
            mode = mode,
            sectorNumber = sector,
            waveInSector = waveInSector,
            totalWaveNumber = totalWave,
            difficulty = profile.difficulty,
            nextId = { ++entityIdSeq }
        )
        sectorName = spawn.sector.name
        enemies.clear()
        enemies.addAll(spawn.enemies)
        boss = spawn.boss
        initialEnemyCount = enemies.size.coerceAtLeast(1)
        formationDir = 1f
        baseMarchSpeed = spawn.marchSpeed
        enemyFireInterval = spawn.enemyFireInterval
        enemyFireTimer = spawn.enemyFireInterval
        diveInterval = spawn.diveInterval
        diveTimer = spawn.diveInterval
        ufoSpawnTimer = 14f
        projectiles.clear()

        if (boss != null) {
            showBanner("LEVEL $sector BOSS: ${boss!!.name}", 2.6f)
            emitSound(SoundEvent.BOSS_WARNING)
        } else if (mode == GameMode.CLASSIC_1978) {
            beatTimer = 0.72f
            showBanner("WAVE $totalWave", 1.5f)
        } else {
            showBanner("LEVEL $sector  •  WAVE $waveInSector", 1.8f)
        }
    }

    private fun updatePlayer(dt: Float, input: PlayerInput) {
        if (comboTimer > 0f) {
            comboTimer -= dt
            if (comboTimer <= 0f) {
                combo = 1
            }
        }

        if (player.invulnTimer > 0f) player.invulnTimer = (player.invulnTimer - dt).coerceAtLeast(0f)
        if (player.dashCooldown > 0f) player.dashCooldown = (player.dashCooldown - dt).coerceAtLeast(0f)
        if (player.fireCooldown > 0f) player.fireCooldown = (player.fireCooldown - dt).coerceAtLeast(0f)
        if (player.muzzleFlashTimer > 0f) player.muzzleFlashTimer = (player.muzzleFlashTimer - dt).coerceAtLeast(0f)

        if (player.weapon != WeaponType.TWIN_PLASMA) {
            player.weaponTimer -= dt
            if (player.weaponTimer <= 0f) {
                player.weapon = WeaponType.TWIN_PLASMA
                player.weaponTimer = 0f
            }
        }
        if (player.wingmanTimer > 0f) {
            player.wingmanTimer = (player.wingmanTimer - dt).coerceAtLeast(0f)
        }

        // Update dash afterimages
        val it = player.afterimages.iterator()
        while (it.hasNext()) {
            val ghost = it.next()
            ghost.alpha -= dt * 4.5f
            if (ghost.alpha <= 0f) it.remove()
        }

        val isClassic = mode == GameMode.CLASSIC_1978

        // Trigger Phase Dash
        if (!isClassic && input.dashRequested && player.dashCooldown <= 0f && player.dashActiveTimer <= 0f) {
            val dir = when {
                abs(input.dashDirHint) > 0.05f -> if (input.dashDirHint > 0f) 1f else -1f
                abs(input.moveAxis) > 0.1f -> if (input.moveAxis > 0f) 1f else -1f
                abs(input.dragDeltaNormalizedX) > 0.002f -> if (input.dragDeltaNormalizedX > 0f) 1f else -1f
                else -> player.lastMoveSign
            }
            player.dashDirection = dir
            player.dashActiveTimer = 0.14f
            player.dashCooldown = player.dashCooldownMax
            player.invulnTimer = maxOf(player.invulnTimer, 0.24f)
            emitSound(SoundEvent.DASH)
            emitHaptic(HapticEvent.DASH)
            spawnBurst(player.x, player.y, 10, profile.selectedTheme.primaryNeonArgb, 220f)
        }

        // Trigger EMP Nova
        if (!isClassic && input.empRequested && player.empCharge >= 1f) {
            triggerEmpNova()
        }

        val prevX = player.x
        if (player.dashActiveTimer > 0f) {
            player.dashActiveTimer -= dt
            player.x += player.dashDirection * 1280f * dt
            player.afterimages.add(Afterimage(player.x, player.y, 0.85f))
        } else {
            val dragUnits = input.dragDeltaNormalizedX * WorldCoords.WORLD_W * profile.dragSensitivity
            val axisUnits = input.moveAxis * 520f * player.chassis.speedMultiplier * dt
            player.x += dragUnits + axisUnits
        }

        player.x = player.x.coerceIn(
            WorldCoords.ARENA_LEFT + player.radius,
            WorldCoords.ARENA_RIGHT - player.radius
        )
        val dx = player.x - prevX
        if (abs(dx) > 0.5f) {
            player.lastMoveSign = if (dx > 0f) 1f else -1f
        }
        player.vx = dx / dt

        // Firing
        val wantsFire = profile.autoFireEnabled || input.manualFireHeld
        val canFire = if (isClassic) {
            player.fireCooldown <= 0f && projectiles.none { it.fromPlayer }
        } else {
            player.fireCooldown <= 0f
        }
        if (wantsFire && canFire) {
            firePlayerWeapon()
        }
    }

    private fun firePlayerWeapon() {
        player.muzzleFlashTimer = 0.095f
        if (mode == GameMode.CLASSIC_1978) {
            projectiles += Projectile(
                x = player.x,
                y = player.y - 22f,
                vx = 0f,
                vy = -1180f,
                fromPlayer = true,
                kind = ProjectileKind.PLAYER_CLASSIC_LASER,
                damage = 1,
                radius = 4.5f
            )
            player.fireCooldown = 0.055f
            classicShotsFired += 1
            emitSound(SoundEvent.FIRE_CLASSIC)
            emitHaptic(HapticEvent.LIGHT_FIRE)
            return
        }
        val rateBoost = player.chassis.fireRateMultiplier * profile.upgrades.fireRateMultiplier()
        val cdMult = profile.difficulty.playerFireCooldownMult
        when (player.weapon) {
            WeaponType.TWIN_PLASMA -> {
                projectiles += Projectile(
                    x = player.x, y = player.y - 22f,
                    vx = 0f, vy = -980f,
                    fromPlayer = true, kind = ProjectileKind.PLAYER_PLASMA, damage = 1, radius = 5f
                )
                player.fireCooldown = (0.24f * cdMult) / rateBoost
                emitSound(SoundEvent.FIRE_PLASMA)
            }
            WeaponType.SPREAD_VULCAN -> {
                val angles = listOf(-0.19f, 0f, 0.19f)
                for (a in angles) {
                    projectiles += Projectile(
                        x = player.x, y = player.y - 22f,
                        vx = sin(a) * 900f, vy = -cos(a) * 900f,
                        fromPlayer = true, kind = ProjectileKind.PLAYER_SPREAD, damage = 1, radius = 4.5f
                    )
                }
                player.fireCooldown = (0.25f * cdMult) / rateBoost
                emitSound(SoundEvent.FIRE_SPREAD)
            }
            WeaponType.PIERCING_RAILGUN -> {
                projectiles += Projectile(
                    x = player.x, y = player.y - 26f,
                    vx = 0f, vy = -1420f,
                    fromPlayer = true, kind = ProjectileKind.PLAYER_RAILGUN,
                    damage = 2, radius = 7f, pierceRemaining = 4
                )
                player.fireCooldown = (0.42f * cdMult) / rateBoost
                emitSound(SoundEvent.FIRE_RAILGUN)
            }
            WeaponType.HOMING_MISSILES -> {
                projectiles += Projectile(
                    x = player.x - 14f, y = player.y - 16f,
                    vx = -90f, vy = -660f,
                    fromPlayer = true, kind = ProjectileKind.PLAYER_MISSILE, damage = 1, radius = 6f
                )
                projectiles += Projectile(
                    x = player.x + 14f, y = player.y - 16f,
                    vx = 90f, vy = -660f,
                    fromPlayer = true, kind = ProjectileKind.PLAYER_MISSILE, damage = 1, radius = 6f
                )
                player.fireCooldown = (0.34f * cdMult) / rateBoost
                emitSound(SoundEvent.FIRE_MISSILE)
            }
        }

        if (player.wingmanTimer > 0f) {
            projectiles += Projectile(
                x = (player.x - 40f).coerceAtLeast(WorldCoords.ARENA_LEFT + 8f),
                y = player.y - 8f,
                vx = 0f, vy = -900f,
                fromPlayer = true, kind = ProjectileKind.PLAYER_PLASMA, damage = 1, radius = 4f
            )
            projectiles += Projectile(
                x = (player.x + 40f).coerceAtMost(WorldCoords.ARENA_RIGHT - 8f),
                y = player.y - 8f,
                vx = 0f, vy = -900f,
                fromPlayer = true, kind = ProjectileKind.PLAYER_PLASMA, damage = 1, radius = 4f
            )
        }
        emitHaptic(HapticEvent.LIGHT_FIRE)
    }

    fun triggerEmpNova() {
        if (player.empCharge < 1f) return
        player.empCharge = 0f
        player.invulnTimer = maxOf(player.invulnTimer, 0.5f)
        shakeTrauma = (shakeTrauma + 0.65f).coerceAtMost(1f)
        shockwaves += Shockwave(
            x = player.x,
            y = player.y,
            radius = 20f,
            maxRadius = 920f,
            life = 0.55f,
            maxLife = 0.55f,
            colorArgb = profile.selectedTheme.primaryNeonArgb,
            isEmp = true
        )
        emitSound(SoundEvent.EMP_NOVA)
        emitHaptic(HapticEvent.EMP_NOVA)

        // Vaporize all enemy projectiles
        val pIt = projectiles.iterator()
        while (pIt.hasNext()) {
            val p = pIt.next()
            if (!p.fromPlayer) {
                spawnBurst(p.x, p.y, 4, profile.selectedTheme.primaryNeonArgb, 130f)
                pIt.remove()
            }
        }

        // Stun & damage all enemies
        val eIt = enemies.listIterator()
        val newlyKilled = mutableListOf<Enemy>()
        while (eIt.hasNext()) {
            val e = eIt.next()
            e.stunnedTimer = maxOf(e.stunnedTimer, 2.2f)
            e.frontShieldHp = 0
            e.hp -= 1
            e.hitFlashTimer = 0.18f
            if (e.hp <= 0) {
                newlyKilled += e
                eIt.remove()
            }
        }
        for (killed in newlyKilled) {
            onEnemyKilled(killed, spawnSplitters = false, grantsEmpCharge = false)
        }

        boss?.let { b ->
            b.stunnedTimer = 1.4f
            b.laserState = BossLaserState.IDLE
            b.laserTimer = 2.8f
            damageBoss(b, b.x, b.y, 10, bypassShield = true)
        }
        flushDeferredMutations()
        showBanner("EMP NOVA DISCHARGED", 1.3f)
    }

    private fun updateUfo(dt: Float) {
        val current = ufo
        val isClassic = mode == GameMode.CLASSIC_1978
        if (current == null) {
            val allowSpawn = if (isClassic) enemies.size >= 8 else boss == null
            if (allowSpawn) {
                ufoSpawnTimer -= dt
                if (ufoSpawnTimer <= 0f) {
                    val fromLeft = rng.nextBoolean()
                    ufo = Ufo(
                        x = if (fromLeft) WorldCoords.ARENA_LEFT - 20f else WorldCoords.ARENA_RIGHT + 20f,
                        vx = if (fromLeft) {
                            if (isClassic) 155f else 165f
                        } else {
                            if (isClassic) -155f else -165f
                        },
                        hp = if (isClassic) 1 else 2 + (sector - 1) / 2
                    )
                    ufoSpawnTimer = if (isClassic) 19f + rng.nextFloat() * 7f else 18f + rng.nextFloat() * 8f
                    emitSound(SoundEvent.UFO_LOOP_START)
                }
            }
            return
        }

        if (current.hitFlash > 0f) current.hitFlash = (current.hitFlash - dt).coerceAtLeast(0f)
        current.x += current.vx * dt
        if (current.x < WorldCoords.ARENA_LEFT - 60f || current.x > WorldCoords.ARENA_RIGHT + 60f) {
            ufo = null
            emitSound(SoundEvent.UFO_LOOP_STOP)
        }
    }

    private fun updateEnemies(dt: Float) {
        if (enemies.isEmpty()) return
        if (mode == GameMode.CLASSIC_1978) {
            updateClassicEnemies(dt)
            return
        }

        val aliveRatio = (enemies.size.toFloat() / initialEnemyCount.toFloat()).coerceIn(0.05f, 1f)
        val speedFactor = 1f + (1f - aliveRatio) * 1.25f
        val currentMarchSpeed = baseMarchSpeed * speedFactor

        // Dynamic heartbeat bass cadence
        beatTimer -= dt
        if (beatTimer <= 0f) {
            beatStep = (beatStep + 1) % 4
            marchAnimFrame = beatStep % 2
            emitSound(SoundEvent.BEAT_PULSE(beatStep))
            beatTimer = (0.68f / speedFactor).coerceIn(0.14f, 0.7f)
        }

        val shiftX = formationDir * currentMarchSpeed * dt
        var edgeReached = false
        for (e in enemies) {
            if (e.stunnedTimer > 0f) e.stunnedTimer = (e.stunnedTimer - dt).coerceAtLeast(0f)
            if (e.hitFlashTimer > 0f) e.hitFlashTimer = (e.hitFlashTimer - dt).coerceAtLeast(0f)
            if (e.fireTelegraphTimer > 0f) e.fireTelegraphTimer = (e.fireTelegraphTimer - dt).coerceAtLeast(0f)

            if (e.stunnedTimer > 0f) continue

            e.homeX += shiftX
            if (e.state == EnemyState.FORMATION) {
                e.x += shiftX
                if (e.x >= WorldCoords.ARENA_RIGHT - 28f && formationDir > 0f) edgeReached = true
                if (e.x <= WorldCoords.ARENA_LEFT + 28f && formationDir < 0f) edgeReached = true
            }
        }

        if (edgeReached) {
            formationDir *= -1f
            val dropY = 16f
            for (e in enemies) {
                e.homeY += dropY
                if (e.state == EnemyState.FORMATION) {
                    e.y += dropY
                }
            }
        }

        // Handle special behaviors (dives & Weaver teleports)
        diveTimer -= dt
        if (diveTimer <= 0f) {
            diveTimer = diveInterval
            if (enemies.count { it.state != EnemyState.FORMATION } < 2) {
                val candidates = enemies.filter {
                    it.state == EnemyState.FORMATION && it.stunnedTimer <= 0f &&
                        (it.type == EnemyType.SCOUT || it.type == EnemyType.WEAVER)
                }
                if (candidates.isNotEmpty()) {
                    val chosen = candidates[rng.nextInt(candidates.size)]
                    if (chosen.type == EnemyType.WEAVER) {
                        chosen.state = EnemyState.BLINK_TELEGRAPH
                        chosen.blinkTimer = 0.65f
                        chosen.blinkTargetX = (chosen.x + if (rng.nextBoolean()) 140f else -140f)
                            .coerceIn(WorldCoords.ARENA_LEFT + 40f, WorldCoords.ARENA_RIGHT - 40f)
                        chosen.blinkTargetY = (chosen.y + 65f).coerceAtMost(WorldCoords.BUNKER_Y - 120f)
                    } else {
                        chosen.state = EnemyState.DIVING
                        chosen.diveTime = 0f
                        chosen.divePhase = rng.nextFloat() * 6.28f
                    }
                }
            }
        }

        val eIt = enemies.iterator()
        while (eIt.hasNext()) {
            val e = eIt.next()
            if (e.stunnedTimer > 0f) continue

            when (e.state) {
                EnemyState.FORMATION -> Unit
                EnemyState.DIVING -> {
                    e.diveTime += dt
                    e.y += 185f * dt
                    val trackDx = (player.x - e.x).coerceIn(-75f, 75f)
                    e.x += (sin(e.diveTime * 3.8f + e.divePhase) * 115f + trackDx * 0.65f) * dt
                    e.x = e.x.coerceIn(WorldCoords.ARENA_LEFT + 20f, WorldCoords.ARENA_RIGHT - 20f)
                    if (hypot(e.x - player.x, e.y - player.y) < e.type.radius * 0.85f + player.radius * 0.68f) {
                        damagePlayer()
                        spawnBurst(e.x, e.y, 12, profile.selectedTheme.dangerNeonArgb, 240f)
                        eIt.remove()
                        continue
                    }
                    if (e.y > WorldCoords.WORLD_H + 30f) {
                        e.state = EnemyState.FORMATION
                        e.x = e.homeX.coerceIn(WorldCoords.ARENA_LEFT + 28f, WorldCoords.ARENA_RIGHT - 28f)
                        e.y = e.homeY
                    }
                }
                EnemyState.BLINK_TELEGRAPH -> {
                    e.blinkTimer -= dt
                    if (e.blinkTimer <= 0f) {
                        spawnBurst(e.x, e.y, 8, profile.selectedTheme.secondaryNeonArgb, 180f)
                        e.x = e.blinkTargetX
                        e.y = e.blinkTargetY
                        e.homeX = e.x
                        e.homeY = e.y
                        e.state = EnemyState.FORMATION
                        spawnBurst(e.x, e.y, 8, profile.selectedTheme.secondaryNeonArgb, 180f)
                        fireEnemyShot(e, aimed = true)
                    }
                }
            }

            // Erode bunkers if formation descends into them
            for (b in bunkers) {
                if (e.y + e.type.radius >= b.top && e.y - e.type.radius <= b.top + b.height) {
                    b.erodeAt(e.x, e.y, e.type.radius + 8f, 3)
                }
            }

            // Breach danger line -> immediate shield loss & push back
            if (e.state == EnemyState.FORMATION && e.y >= WorldCoords.DANGER_LINE_Y) {
                damagePlayer()
                for (rem in enemies) {
                    rem.y -= 130f
                    rem.homeY -= 130f
                }
                break
            }
        }

        // Enemy firing (multi-shooter volleys with partial player aiming)
        enemyFireTimer -= dt
        if (enemyFireTimer <= 0f && enemies.isNotEmpty()) {
            enemyFireTimer = enemyFireInterval * (0.72f + rng.nextFloat() * 0.48f)
            val maxActiveEnemyShots = when (profile.difficulty) {
                cz.radekvlk.voidvanguard.model.DifficultyLevel.EASY -> 5
                cz.radekvlk.voidvanguard.model.DifficultyLevel.NORMAL -> 7
                cz.radekvlk.voidvanguard.model.DifficultyLevel.HARD -> 10
            }
            val activeEnemyShots = projectiles.count { !it.fromPlayer }
            val shooters = enemies.filter { it.stunnedTimer <= 0f && it.y < WorldCoords.BUNKER_Y - 40f }
            if (activeEnemyShots < maxActiveEnemyShots && shooters.isNotEmpty()) {
                val volleyCount = when {
                    sector >= 4 && waveInSector >= 3 -> 3
                    sector >= 2 || waveInSector >= 2 -> 2
                    else -> 1
                }.coerceAtMost(profile.difficulty.maxVolleyShooters).coerceAtMost(shooters.size)
                val pickedIndices = HashSet<Int>(volleyCount)
                repeat(volleyCount) {
                    var idx = rng.nextInt(shooters.size)
                    var tries = 0
                    while (idx in pickedIndices && tries < 4) {
                        idx = rng.nextInt(shooters.size)
                        tries++
                    }
                    pickedIndices.add(idx)
                    val shooter = shooters[idx]
                    shooter.fireTelegraphTimer = 0.28f
                    val aimed = shooter.type == EnemyType.WEAVER || rng.nextFloat() < profile.difficulty.aimedShotChance
                    fireEnemyShot(shooter, aimed = aimed)
                }
            }
        }
    }

    private fun updateClassicEnemies(dt: Float) {
        for (e in enemies) {
            if (e.hitFlashTimer > 0f) e.hitFlashTimer = (e.hitFlashTimer - dt).coerceAtLeast(0f)
            if (e.fireTelegraphTimer > 0f) e.fireTelegraphTimer = (e.fireTelegraphTimer - dt).coerceAtLeast(0f)
        }

        val frac = ((enemies.size - 1).coerceAtLeast(0)) / 54f
        val curve = 0.082f + 0.78f * (frac * frac * 0.45f + frac * 0.55f)
        val waveFactor = 1f + (totalWave - 1).coerceAtMost(8) * 0.035f
        val interval = (curve / (profile.difficulty.enemySpeedMult * waveFactor)).coerceIn(0.08f, 0.96f)

        beatTimer = minOf(beatTimer, interval) - dt
        if (beatTimer <= 0f) {
            beatTimer = interval
            beatStep = (beatStep + 1) % 4
            marchAnimFrame = beatStep % 2
            emitSound(SoundEvent.BEAT_PULSE(beatStep))

            val stepMag = if (enemies.size <= 2) 12f else 9f
            val shiftX = formationDir * stepMag
            var edgeReached = false
            for (e in enemies) {
                val nextX = e.x + shiftX
                if (nextX >= WorldCoords.ARENA_RIGHT - 28f && formationDir > 0f) {
                    edgeReached = true
                    break
                }
                if (nextX <= WorldCoords.ARENA_LEFT + 28f && formationDir < 0f) {
                    edgeReached = true
                    break
                }
            }

            if (edgeReached) {
                formationDir *= -1f
                val dropY = 18f
                for (e in enemies) {
                    e.y += dropY
                    e.homeY += dropY
                }
            } else {
                for (e in enemies) {
                    e.x += shiftX
                    e.homeX += shiftX
                }
            }

            var invaded = false
            for (e in enemies) {
                for (b in bunkers) {
                    if (e.y + e.type.radius >= b.top && e.y - e.type.radius <= b.top + b.height) {
                        b.erodeAt(e.x, e.y, e.type.radius + 8f, 3)
                    }
                }
                if (e.y + e.type.radius >= WorldCoords.DANGER_LINE_Y) {
                    invaded = true
                }
            }

            if (invaded) {
                player.lives = 0
                phase = GamePhase.GAME_OVER
                ufo = null
                emitSound(SoundEvent.UFO_LOOP_STOP)
                emitSound(SoundEvent.PLAYER_HIT)
                emitSound(SoundEvent.GAME_OVER)
                emitHaptic(HapticEvent.PLAYER_HIT)
                showBanner("DEFENSE LINE BREACHED!", 2.5f)
                return
            }
        }

        // Classic bottom-of-column firing (Squiggly, Plunger, Rolling)
        enemyFireTimer -= dt
        if (enemyFireTimer <= 0f && enemies.isNotEmpty()) {
            enemyFireTimer = enemyFireInterval * (0.72f + rng.nextFloat() * 0.45f)
            val maxEnemyShots = when (profile.difficulty) {
                cz.radekvlk.voidvanguard.model.DifficultyLevel.EASY -> 2
                cz.radekvlk.voidvanguard.model.DifficultyLevel.NORMAL -> 3
                cz.radekvlk.voidvanguard.model.DifficultyLevel.HARD -> 4
            }
            val activeEnemyShots = projectiles.count { !it.fromPlayer }
            if (activeEnemyShots < maxEnemyShots) {
                val bottomByCol = LinkedHashMap<Int, Enemy>(11)
                for (e in enemies) {
                    if (e.y >= WorldCoords.BUNKER_Y - 24f) continue
                    val colKey = (e.homeX / 30f).toInt()
                    val existing = bottomByCol[colKey]
                    if (existing == null || e.y > existing.y) {
                        bottomByCol[colKey] = e
                    }
                }
                val bottomShooters = bottomByCol.values.sortedBy { it.x }
                if (bottomShooters.isNotEmpty()) {
                    val roll = rng.nextFloat()
                    val (shooter, kind, vy) = when {
                        roll < 0.26f -> {
                            // Rolling shot: aimed from column closest to player
                            val nearest = bottomShooters.minBy { abs(it.x - player.x) }
                            Triple(nearest, ProjectileKind.ENEMY_ROLLING, 275f)
                        }
                        roll < 0.65f -> {
                            // Plunger shot: sweeps across columns
                            val picked = bottomShooters[plungerColumnCursor % bottomShooters.size]
                            plungerColumnCursor = (plungerColumnCursor + 1) % bottomShooters.size
                            Triple(picked, ProjectileKind.ENEMY_PLUNGER, 255f)
                        }
                        else -> {
                            // Squiggly shot: random column, fast
                            val picked = bottomShooters[rng.nextInt(bottomShooters.size)]
                            Triple(picked, ProjectileKind.ENEMY_SQUIGGLY, 310f)
                        }
                    }
                    shooter.fireTelegraphTimer = 0.16f
                    projectiles += Projectile(
                        x = shooter.x,
                        y = shooter.y + 16f,
                        vx = 0f,
                        vy = vy,
                        fromPlayer = false,
                        kind = kind,
                        damage = 1,
                        radius = 5.5f
                    )
                    emitSound(SoundEvent.ENEMY_FIRE)
                }
            }
        }
    }

    private fun fireEnemyShot(enemy: Enemy, aimed: Boolean) {
        when (enemy.type) {
            EnemyType.STRIKER -> {
                projectiles += Projectile(
                    x = enemy.x - 10f, y = enemy.y + 18f,
                    vx = -26f, vy = 265f,
                    fromPlayer = false, kind = ProjectileKind.ENEMY_PLASMA, damage = 1, radius = 5.5f
                )
                projectiles += Projectile(
                    x = enemy.x + 10f, y = enemy.y + 18f,
                    vx = 26f, vy = 265f,
                    fromPlayer = false, kind = ProjectileKind.ENEMY_PLASMA, damage = 1, radius = 5.5f
                )
            }
            EnemyType.AEGIS -> {
                projectiles += Projectile(
                    x = enemy.x, y = enemy.y + 20f,
                    vx = 0f, vy = 245f,
                    fromPlayer = false, kind = ProjectileKind.ENEMY_HEAVY, damage = 1, radius = 7.5f
                )
            }
            else -> {
                val vx: Float
                val vy: Float
                if (aimed) {
                    val dx = player.x - enemy.x
                    val dy = (player.y - enemy.y).coerceAtLeast(140f)
                    val len = hypot(dx, dy).coerceAtLeast(1f)
                    val speed = 285f
                    vx = (dx / len) * speed
                    vy = (dy / len) * speed
                } else {
                    vx = 0f
                    vy = 265f
                }
                projectiles += Projectile(
                    x = enemy.x, y = enemy.y + 16f,
                    vx = vx, vy = vy,
                    fromPlayer = false, kind = ProjectileKind.ENEMY_PLASMA, damage = 1, radius = 5f
                )
            }
        }
    }

    private fun updateBoss(dt: Float) {
        val b = boss ?: return
        b.combatTime += dt
        if (b.hitFlashTimer > 0f) b.hitFlashTimer = (b.hitFlashTimer - dt).coerceAtLeast(0f)
        if (b.attackTelegraphTimer > 0f) b.attackTelegraphTimer = (b.attackTelegraphTimer - dt).coerceAtLeast(0f)
        if (b.shieldPulseTimer > 0f) b.shieldPulseTimer = (b.shieldPulseTimer - dt).coerceAtLeast(0f)
        if (b.lungeTimer > 0f) b.lungeTimer = (b.lungeTimer - dt).coerceAtLeast(0f)
        if (b.damageSparkTimer > 0f) b.damageSparkTimer = (b.damageSparkTimer - dt).coerceAtLeast(0f)
        for (t in b.turrets) {
            if (t.hitFlash > 0f) t.hitFlash = (t.hitFlash - dt).coerceAtLeast(0f)
        }
        if (b.stunnedTimer > 0f) {
            b.stunnedTimer = (b.stunnedTimer - dt).coerceAtLeast(0f)
            return
        }

        // Dramatic descent entrance into the arena
        if (b.entranceProgress < 1f) {
            b.entranceProgress = (b.entranceProgress + dt / 0.75f).coerceAtMost(1f)
            val t = b.entranceProgress
            val easeOut = 1f - (1f - t) * (1f - t)
            b.y = 48f + (b.baseY - 48f) * easeOut
        }

        // 3-phase escalation: Phase II < 60% HP, Phase III Critical Overdrive < 28% HP
        if (b.hpFraction < 0.60f && b.phase == 1) {
            b.phase = 2
            b.vx = (if (b.vx >= 0f) 1f else -1f) * abs(b.vx) * 1.25f
            shockwaves += Shockwave(
                x = b.x, y = b.y, radius = 18f, maxRadius = 340f,
                life = 0.45f, maxLife = 0.45f, colorArgb = profile.selectedTheme.bossNeonArgb
            )
            showBanner("${b.name} — PHASE II OVERCHARGE!", 1.8f)
            shakeTrauma = (shakeTrauma + 0.5f).coerceAtMost(1f)
            emitSound(SoundEvent.BOSS_WARNING)
        }
        if (b.hpFraction < 0.28f && b.phase == 2) {
            b.phase = 3
            b.vx = (if (b.vx >= 0f) 1f else -1f) * abs(b.vx) * 1.18f
            shockwaves += Shockwave(
                x = b.x, y = b.y, radius = 24f, maxRadius = 440f,
                life = 0.55f, maxLife = 0.55f, colorArgb = 0xFFFFE066L
            )
            showBanner("${b.name} — CRITICAL OVERDRIVE!", 1.9f)
            shakeTrauma = (shakeTrauma + 0.68f).coerceAtMost(1f)
            emitSound(SoundEvent.BOSS_WARNING)
        }

        // Battle-damage sparks when heavily damaged
        if (b.hpFraction < 0.45f && b.damageSparkTimer <= 0f) {
            b.damageSparkTimer = 0.22f
            val rx = (rng.nextFloat() - 0.5f) * b.width * 0.65f
            val ry = (rng.nextFloat() - 0.5f) * b.height * 0.45f
            spawnBurst(b.x + rx, b.y + ry, 3, 0xFFFFB02EL, 120f)
            for (t in b.turrets) {
                if (!t.isAlive && rng.nextFloat() < 0.45f) {
                    spawnBurst(b.x + t.offsetX, b.y + t.offsetY, 2, 0xFFFF4D2EL, 95f)
                }
            }
        }

        // Movement & hover flight (paused during laser firing)
        if (b.laserState == BossLaserState.IDLE) {
            b.x += b.vx * dt
            val halfW = b.width * 0.5f + 24f
            if (b.x <= WorldCoords.ARENA_LEFT + halfW) {
                b.x = WorldCoords.ARENA_LEFT + halfW
                b.vx = abs(b.vx)
            } else if (b.x >= WorldCoords.ARENA_RIGHT - halfW) {
                b.x = WorldCoords.ARENA_RIGHT - halfW
                b.vx = -abs(b.vx)
            }
            if (b.entranceProgress >= 1f) {
                val hoverAmp = when (b.archetype) {
                    BossArchetype.QUANTUM_PHANTOM -> 16f
                    BossArchetype.OMEGA_INVADER -> 10f
                    else -> 12f
                }
                val hoverFreq = if (b.phase >= 2) 2.6f else 1.8f
                val lungeOffset = if (b.lungeTimer > 0f) {
                    sin(((b.lungeTimer / 0.90f).coerceIn(0f, 1f)) * PI.toFloat()) * 48f
                } else {
                    0f
                }
                b.y = b.baseY + sin(b.combatTime * hoverFreq) * hoverAmp + lungeOffset
            }
        }

        val phaseRateMult = when (b.phase) {
            1 -> 1f
            2 -> 1.35f
            else -> 1.65f
        }

        // Turret fire (archetype-specific turret weapon kits)
        for (t in b.turrets) {
            if (!t.isAlive) continue
            t.fireTimer -= dt * phaseRateMult
            if (t.fireTimer <= 0f) {
                t.fireTimer = fireBossTurret(b, t)
            }
        }

        // Core signature barrage (distinct per boss archetype)
        b.barrageTimer -= dt * phaseRateMult
        if (b.barrageTimer <= 0f) {
            b.barrageTimer = fireBossCoreBarrage(b)
        }

        // Sequential carpet-bombing run (Hydra Carrier)
        if (b.carpetBombRemaining > 0) {
            b.carpetBombTimer -= dt
            if (b.carpetBombTimer <= 0f) {
                b.carpetBombTimer = 0.17f
                val stepIndex = b.carpetBombRemaining
                val offset = ((stepIndex % 3) - 1) * 68f * b.carpetBombDir
                val dropX = (b.x + offset).coerceIn(WorldCoords.ARENA_LEFT + 30f, WorldCoords.ARENA_RIGHT - 30f)
                projectiles += Projectile(
                    x = dropX,
                    y = b.y + b.height * 0.48f,
                    vx = b.vx * 0.18f,
                    vy = 225f,
                    fromPlayer = false,
                    kind = ProjectileKind.BOSS_BOMB,
                    damage = 2,
                    radius = 8f,
                    life = 5f
                )
                b.carpetBombRemaining -= 1
                emitSound(SoundEvent.ENEMY_FIRE)
            }
        }

        // Boss archetype signature mechanics
        updateBossArchetypeSpecial(b, dt)

        // Archetype-specific beam weapon
        updateBossBeam(b, dt)
    }

    private fun fireBossTurret(b: Boss, t: BossTurret): Float {
        val tx = b.x + t.offsetX
        val ty = b.y + t.offsetY + 14f
        val dx = player.x - tx
        val dy = (player.y - ty).coerceAtLeast(120f)
        val aim = atan2(dx, dy)
        return when (b.archetype) {
            BossArchetype.CYBER_KRAKEN -> {
                if (b.weaponTier > 0 && rng.nextBoolean()) {
                    val wallSign = if (t.offsetX < 0f) -1f else 1f
                    val angle = wallSign * 0.62f
                    projectiles += Projectile(
                        x = tx, y = ty,
                        vx = sin(angle) * 310f, vy = cos(angle) * 310f,
                        fromPlayer = false, kind = ProjectileKind.BOSS_BOUNCE, damage = 1, radius = 15f,
                        life = 6f, bouncesRemaining = 2
                    )
                } else {
                    projectiles += Projectile(
                        x = tx, y = ty,
                        vx = sin(aim) * 290f, vy = cos(aim) * 290f,
                        fromPlayer = false, kind = ProjectileKind.BOSS_WAVE_BOLT, damage = 1, radius = 7f,
                        life = 5f,
                        waveAmp = 95f,
                        waveFreq = 6.2f,
                        wavePhase = if (t.id % 2 == 0) 0f else PI.toFloat()
                    )
                }
                1.30f + rng.nextFloat() * 0.42f
            }
            BossArchetype.IRON_SCORPION -> {
                val wallSign = if (t.offsetX < 0f) -1f else 1f
                val angle = wallSign * (0.58f + rng.nextFloat() * 0.18f)
                projectiles += Projectile(
                    x = tx, y = ty,
                    vx = sin(angle) * 310f, vy = cos(angle) * 310f,
                    fromPlayer = false, kind = ProjectileKind.BOSS_BOUNCE, damage = 1, radius = 15f,
                    life = 6f,
                    bouncesRemaining = 2 + if (b.phase >= 2 || b.weaponTier > 0) 1 else 0
                )
                1.55f + rng.nextFloat() * 0.45f
            }
            BossArchetype.HYDRA_CARRIER -> {
                val sideSign = if (t.offsetX > 0f) 1f else if (t.offsetX < 0f) -1f else if (rng.nextBoolean()) 1f else -1f
                projectiles += Projectile(
                    x = tx, y = ty,
                    vx = sideSign * 95f, vy = 185f,
                    fromPlayer = false, kind = ProjectileKind.BOSS_HOMING, damage = 1, radius = 9f,
                    life = 5.5f,
                    homingTimer = 1.85f + b.weaponTier * 0.25f
                )
                1.85f + rng.nextFloat() * 0.50f
            }
            BossArchetype.QUANTUM_PHANTOM -> {
                projectiles += Projectile(
                    x = tx, y = ty,
                    vx = sin(aim * 0.85f) * 290f, vy = cos(aim * 0.85f) * 290f,
                    fromPlayer = false, kind = ProjectileKind.BOSS_SPLIT_ORB, damage = 1, radius = 9f,
                    life = 4.5f,
                    splitTimer = 0.72f + rng.nextFloat() * 0.16f
                )
                1.65f + rng.nextFloat() * 0.50f
            }
            BossArchetype.OMEGA_INVADER -> {
                val isOuter = t.id == 1 || t.id == 4
                if (isOuter) {
                    if (b.phase >= 2) {
                        projectiles += Projectile(
                            x = tx, y = ty,
                            vx = sin(aim) * 290f, vy = cos(aim) * 290f,
                            fromPlayer = false, kind = ProjectileKind.BOSS_SPLIT_ORB, damage = 1, radius = 9f,
                            life = 4.5f,
                            splitTimer = 0.75f
                        )
                    } else {
                        val wallSign = if (t.offsetX < 0f) -1f else 1f
                        val angle = wallSign * 0.62f
                        projectiles += Projectile(
                            x = tx, y = ty,
                            vx = sin(angle) * 320f, vy = cos(angle) * 320f,
                            fromPlayer = false, kind = ProjectileKind.BOSS_BOUNCE, damage = 1, radius = 15f,
                            life = 6f,
                            bouncesRemaining = 2 + if (b.weaponTier > 0) 1 else 0
                        )
                    }
                    1.60f + rng.nextFloat() * 0.45f
                } else {
                    val sideSign = if (t.offsetX < 0f) -1f else 1f
                    projectiles += Projectile(
                        x = tx, y = ty,
                        vx = sideSign * 75f, vy = 190f,
                        fromPlayer = false, kind = ProjectileKind.BOSS_HOMING, damage = 1, radius = 9f,
                        life = 5.5f,
                        homingTimer = 1.85f + b.weaponTier * 0.25f
                    )
                    2.0f + rng.nextFloat() * 0.55f
                }
            }
        }
    }

    private fun fireBossCoreBarrage(b: Boss): Float {
        return when (b.archetype) {
            BossArchetype.CYBER_KRAKEN -> {
                val count = when {
                    b.phase >= 3 -> 8
                    b.phase == 2 -> 6
                    else -> 4
                }
                val amp = 145f + b.phase * 25f
                for (i in 0 until count) {
                    val frac = (i - (count - 1) * 0.5f) / count.coerceAtLeast(1)
                    val baseVx = frac * 170f
                    projectiles += Projectile(
                        x = b.x + frac * 120f,
                        y = b.y + b.height * 0.45f,
                        vx = baseVx,
                        vy = 260f,
                        fromPlayer = false,
                        kind = ProjectileKind.BOSS_WAVE_BOLT,
                        damage = 1,
                        radius = 7f,
                        life = 5f,
                        waveAmp = amp,
                        waveFreq = 5.4f,
                        wavePhase = if (i % 2 == 0) 0f else PI.toFloat()
                    )
                }
                2.15f
            }
            BossArchetype.IRON_SCORPION -> {
                val mortarOffsets = if (b.phase >= 2) listOf(-120f, 0f, 120f) else listOf(-75f, 75f)
                val sx = b.x
                val sy = b.y - b.height * 0.35f
                for (offset in mortarOffsets) {
                    val tx = (player.x + offset).coerceIn(WorldCoords.ARENA_LEFT + 55f, WorldCoords.ARENA_RIGHT - 55f)
                    val ty = WorldCoords.PLAYER_Y
                    val flightSec = 1.45f
                    projectiles += Projectile(
                        x = sx,
                        y = sy,
                        vx = (tx - sx) / flightSec,
                        vy = 180f,
                        fromPlayer = false,
                        kind = ProjectileKind.BOSS_MORTAR,
                        damage = 1,
                        radius = 9f,
                        life = 4.5f,
                        targetX = tx,
                        targetY = ty,
                        blastRadius = 72f
                    )
                }
                emitSound(SoundEvent.BOSS_WARNING)
                2.35f
            }
            BossArchetype.HYDRA_CARRIER -> {
                b.carpetBombRemaining = 5 + b.phase * 2
                b.carpetBombTimer = 0.01f
                b.carpetBombDir = if (b.vx >= 0f) 1f else -1f
                b.attackTelegraphTimer = 0.32f
                2.70f
            }
            BossArchetype.QUANTUM_PHANTOM -> {
                val aim = atan2(player.x - b.x, (player.y - b.y).coerceAtLeast(140f))
                for (offset in listOf(-0.30f, 0f, 0.30f)) {
                    val a = aim + offset
                    projectiles += Projectile(
                        x = b.x + offset * 120f,
                        y = b.y + b.height * 0.45f,
                        vx = sin(a) * 285f,
                        vy = cos(a) * 285f,
                        fromPlayer = false,
                        kind = ProjectileKind.BOSS_SPLIT_ORB,
                        damage = 1,
                        radius = 9f,
                        life = 4.5f,
                        splitTimer = 0.70f
                    )
                }
                2.15f
            }
            BossArchetype.OMEGA_INVADER -> {
                val cycle = b.weaponCycleIndex
                b.weaponCycleIndex = (b.weaponCycleIndex + 1) % 3
                when (cycle) {
                    0 -> {
                        b.activeStanceLabel = "STANCE: SAWBLADE & MORTAR SIEGE"
                        for (side in listOf(-1f, 1f)) {
                            val tx = (player.x + side * 95f).coerceIn(WorldCoords.ARENA_LEFT + 55f, WorldCoords.ARENA_RIGHT - 55f)
                            val sx = b.x + side * 52f
                            val sy = b.y + b.height * 0.30f
                            projectiles += Projectile(
                                x = sx, y = sy,
                                vx = (tx - sx) / 1.45f, vy = 185f,
                                fromPlayer = false, kind = ProjectileKind.BOSS_MORTAR, damage = 1, radius = 9f,
                                life = 4.5f, targetX = tx, targetY = WorldCoords.PLAYER_Y, blastRadius = 72f
                            )
                            val bounceAngle = side * 0.65f
                            projectiles += Projectile(
                                x = b.x + side * 104f,
                                y = b.y + b.height * 0.42f,
                                vx = sin(bounceAngle) * 315f,
                                vy = cos(bounceAngle) * 315f,
                                fromPlayer = false,
                                kind = ProjectileKind.BOSS_BOUNCE,
                                damage = 1,
                                radius = 15f,
                                life = 6f,
                                bouncesRemaining = 2 + if (b.phase >= 3) 1 else 0
                            )
                        }
                    }
                    1 -> {
                        b.activeStanceLabel = "STANCE: LIGHTNING & MISSILE STORM"
                        val lanes = if (b.phase >= 2) 6 else 4
                        for (i in 0 until lanes) {
                            val side = if (i % 2 == 0) -1f else 1f
                            projectiles += Projectile(
                                x = b.x + side * (36f + i * 18f),
                                y = b.y + b.height * 0.45f,
                                vx = -side * 75f,
                                vy = 265f,
                                fromPlayer = false,
                                kind = ProjectileKind.BOSS_WAVE_BOLT,
                                damage = 1,
                                radius = 7f,
                                life = 5f,
                                waveAmp = 155f,
                                waveFreq = 5.6f,
                                wavePhase = if (side > 0f) 0f else PI.toFloat()
                            )
                        }
                        for (side in listOf(-1f, 1f)) {
                            projectiles += Projectile(
                                x = b.x + side * 88f, y = b.y + 34f,
                                vx = side * 95f, vy = 190f,
                                fromPlayer = false, kind = ProjectileKind.BOSS_HOMING, damage = 1, radius = 9f,
                                life = 5.5f, homingTimer = 1.85f
                            )
                        }
                    }
                    else -> {
                        b.activeStanceLabel = "STANCE: SOVEREIGN PRISM BARRAGE"
                        val fan = when {
                            b.phase >= 3 -> 11
                            b.phase == 2 -> 9
                            else -> 7
                        }
                        val spread = if (fan >= 9) 0.15f else 0.18f
                        for (i in 0 until fan) {
                            val angle = (i - (fan - 1) * 0.5f) * spread
                            projectiles += Projectile(
                                x = b.x, y = b.y + b.height * 0.45f,
                                vx = sin(angle) * 305f, vy = cos(angle) * 305f,
                                fromPlayer = false, kind = ProjectileKind.BOSS_ORB, damage = 1, radius = 6.5f
                            )
                        }
                        for (side in listOf(-1f, 1f)) {
                            val a = side * 0.30f
                            projectiles += Projectile(
                                x = b.x + side * 72f, y = b.y + b.height * 0.44f,
                                vx = sin(a) * 285f, vy = cos(a) * 285f,
                                fromPlayer = false, kind = ProjectileKind.BOSS_SPLIT_ORB, damage = 1, radius = 9f,
                                life = 4.5f, splitTimer = 0.72f
                            )
                        }
                    }
                }
                2.25f
            }
        }
    }

    private fun updateBossBeam(b: Boss, dt: Float) {
        if (b.beamMode == BossBeamMode.NONE) {
            b.laserState = BossLaserState.IDLE
            return
        }
        b.laserTimer -= dt
        when (b.laserState) {
            BossLaserState.IDLE -> {
                if (b.laserTimer <= 0f) {
                    b.laserState = BossLaserState.TELEGRAPH
                    b.laserX = b.x
                    b.laserTargetX = player.x
                    when (b.beamMode) {
                        BossBeamMode.FLAME_CONE -> {
                            b.laserTimer = 0.95f
                            b.lungeTimer = 0.95f
                            b.attackTelegraphTimer = 0.95f
                        }
                        BossBeamMode.DIAGONAL_X -> {
                            b.laserTimer = 1.15f
                        }
                        BossBeamMode.TRI_OVERDRIVE -> {
                            b.laserTimer = 1.25f
                        }
                        BossBeamMode.NONE -> Unit
                    }
                    emitSound(SoundEvent.BOSS_WARNING)
                }
            }
            BossLaserState.TELEGRAPH -> {
                if (b.beamMode != BossBeamMode.DIAGONAL_X) {
                    b.laserX = b.x
                }
                if (b.laserTimer <= 0f) {
                    b.laserState = BossLaserState.FIRING
                    when (b.beamMode) {
                        BossBeamMode.FLAME_CONE -> {
                            b.laserTimer = 1.35f
                            b.lungeTimer = 1.35f
                            b.flameEmitTimer = 0f
                            emitSound(SoundEvent.BOSS_LASER)
                        }
                        BossBeamMode.DIAGONAL_X -> {
                            b.laserTimer = 0.80f
                            emitSound(SoundEvent.BOSS_LASER)
                        }
                        BossBeamMode.TRI_OVERDRIVE -> {
                            b.laserTimer = 0.80f
                            emitSound(SoundEvent.BOSS_LASER)
                        }
                        BossBeamMode.NONE -> Unit
                    }
                }
            }
            BossLaserState.FIRING -> {
                when (b.beamMode) {
                    BossBeamMode.NONE -> Unit
                    BossBeamMode.FLAME_CONE -> {
                        b.flameEmitTimer -= dt
                        if (b.flameEmitTimer <= 0f) {
                            b.flameEmitTimer = 0.09f
                            val aim = atan2(b.laserTargetX - b.x, (WorldCoords.PLAYER_Y - b.y).coerceAtLeast(180f))
                            val sweep = sin(b.combatTime * 6.5f) * 0.14f
                            for (clawSign in listOf(-1f, 1f)) {
                                val cx = b.x + clawSign * 86f
                                val cy = b.y + 42f
                                for (delta in listOf(-0.34f, 0f, 0.34f)) {
                                    val a = aim + sweep + delta
                                    projectiles += Projectile(
                                        x = cx,
                                        y = cy,
                                        vx = sin(a) * 410f,
                                        vy = cos(a) * 410f,
                                        fromPlayer = false,
                                        kind = ProjectileKind.BOSS_FLAME,
                                        damage = 1,
                                        radius = 12f,
                                        life = 0.95f
                                    )
                                }
                            }
                            emitSound(SoundEvent.ENEMY_FIRE)
                        }
                    }
                    BossBeamMode.DIAGONAL_X -> {
                        val y0 = b.y + b.height * 0.35f
                        val x0L = (b.x - 120f).coerceAtLeast(WorldCoords.ARENA_LEFT + 20f)
                        val x0R = (b.x + 120f).coerceAtMost(WorldCoords.ARENA_RIGHT - 20f)
                        val x1R = (b.laserTargetX + 185f).coerceIn(WorldCoords.ARENA_LEFT + 30f, WorldCoords.ARENA_RIGHT - 30f)
                        val x1L = (b.laserTargetX - 185f).coerceIn(WorldCoords.ARENA_LEFT + 30f, WorldCoords.ARENA_RIGHT - 30f)
                        applyDiagonalBeamDamage(x0L, y0, x1R, WorldCoords.WORLD_H)
                        applyDiagonalBeamDamage(x0R, y0, x1L, WorldCoords.WORLD_H)
                    }
                    BossBeamMode.TRI_OVERDRIVE -> {
                        b.laserX += (b.laserTargetX - b.laserX) * (dt * 1.55f)
                        applyBeamDamageAt(b.laserX)
                        if (b.phase >= 2) {
                            val flankOffset = 195f
                            val leftX = (b.laserX - flankOffset)
                                .coerceIn(WorldCoords.ARENA_LEFT + 22f, WorldCoords.ARENA_RIGHT - 22f)
                            val rightX = (b.laserX + flankOffset)
                                .coerceIn(WorldCoords.ARENA_LEFT + 22f, WorldCoords.ARENA_RIGHT - 22f)
                            applyBeamDamageAt(leftX)
                            applyBeamDamageAt(rightX)
                        }
                    }
                }
                if (b.laserTimer <= 0f) {
                    b.laserState = BossLaserState.IDLE
                    val baseCd = when (b.archetype) {
                        BossArchetype.IRON_SCORPION -> 3.6f
                        BossArchetype.QUANTUM_PHANTOM -> 4.0f
                        else -> 4.3f
                    }
                    b.laserTimer = when {
                        b.phase >= 3 -> baseCd * 0.62f
                        b.phase == 2 -> baseCd * 0.74f
                        else -> baseCd
                    }
                }
            }
        }
    }

    private fun diagonalRayXAtY(xStart: Float, yStart: Float, xEnd: Float, yEnd: Float, y: Float): Float {
        val denom = (yEnd - yStart).coerceAtLeast(1f)
        val t = ((y - yStart) / denom).coerceIn(0f, 1f)
        return xStart + (xEnd - xStart) * t
    }

    private fun applyDiagonalBeamDamage(xStart: Float, yStart: Float, xEnd: Float, yEnd: Float) {
        for (bunker in bunkers) {
            val bx = diagonalRayXAtY(xStart, yStart, xEnd, yEnd, bunker.centerY)
            if (abs(bx - bunker.centerX) <= bunker.width * 0.5f + 16f) {
                bunker.erodeAt(bx, bunker.centerY, 18f, 1)
            }
        }
        val px = diagonalRayXAtY(xStart, yStart, xEnd, yEnd, player.y)
        if (abs(player.x - px) < player.radius + 15f && player.invulnTimer <= 0f) {
            damagePlayer()
        }
    }

    private fun applyBeamDamageAt(beamX: Float) {
        for (bunker in bunkers) {
            if (abs(beamX - bunker.centerX) <= bunker.width * 0.5f + 16f) {
                bunker.erodeAt(beamX, bunker.centerY, 18f, 1)
            }
        }
        if (abs(player.x - beamX) < player.radius + 15f && player.invulnTimer <= 0f) {
            damagePlayer()
        }
    }

    private fun updateBossArchetypeSpecial(b: Boss, dt: Float) {
        when (b.archetype) {
            BossArchetype.CYBER_KRAKEN -> {
                b.specialTimer -= dt
                if (b.specialTimer <= 0f) {
                    b.specialTimer = when {
                        b.phase >= 3 -> 2.3f
                        b.phase == 2 -> 2.9f
                        else -> 3.6f
                    }
                    b.attackTelegraphTimer = 0.35f
                    val dx = player.x - b.x
                    val dy = (player.y - b.y).coerceAtLeast(160f)
                    val baseAngle = atan2(dx, dy)
                    val offsets = if (b.phase >= 2) {
                        listOf(-0.34f, -0.20f, -0.07f, 0.07f, 0.20f, 0.34f)
                    } else {
                        listOf(-0.26f, -0.09f, 0.09f, 0.26f)
                    }
                    offsets.forEachIndexed { idx, offset ->
                        val a = baseAngle + offset
                        projectiles += Projectile(
                            x = b.x + sin(offset) * 64f,
                            y = b.y + b.height * 0.52f,
                            vx = sin(a) * 265f,
                            vy = cos(a) * 265f,
                            fromPlayer = false,
                            kind = ProjectileKind.BOSS_WAVE_BOLT,
                            damage = 1,
                            radius = 6.5f,
                            life = 5f,
                            waveAmp = 120f + b.phase * 20f,
                            waveFreq = 5.4f,
                            wavePhase = if (idx % 2 == 0) 0f else PI.toFloat()
                        )
                    }
                    val mineCount = 2 + b.phase
                    for (m in 0 until mineCount) {
                        val frac = (m - (mineCount - 1) * 0.5f) / mineCount.coerceAtLeast(1)
                        projectiles += Projectile(
                            x = (b.x + frac * 240f).coerceIn(WorldCoords.ARENA_LEFT + 36f, WorldCoords.ARENA_RIGHT - 36f),
                            y = b.y + b.height * 0.45f,
                            vx = frac * 48f,
                            vy = 105f,
                            fromPlayer = false,
                            kind = ProjectileKind.BOSS_MINE,
                            damage = 1,
                            radius = 16f,
                            life = 4.5f,
                            splitTimer = 1.85f + m * 0.25f,
                            blastRadius = 78f
                        )
                    }
                    emitSound(SoundEvent.BOSS_WARNING)
                }
            }
            BossArchetype.IRON_SCORPION -> {
                b.specialTimer -= dt
                if (b.specialTimer <= 0f) {
                    b.specialTimer = when {
                        b.phase >= 3 -> 2.5f
                        b.phase == 2 -> 3.1f
                        else -> 3.9f
                    }
                    b.lungeTimer = 0.90f
                    b.attackTelegraphTimer = 0.40f
                    val shotsPerClaw = if (b.phase >= 2) 3 else 2
                    for (clawSign in listOf(-1f, 1f)) {
                        val cx = b.x + clawSign * 108f
                        val cy = b.y + 42f
                        val dx = player.x - cx
                        val dy = (player.y - cy).coerceAtLeast(150f)
                        val aim = atan2(dx, dy)
                        spawnBurst(cx, cy, 8, 0xFFFFB000L, 175f)
                        for (k in 0 until shotsPerClaw) {
                            val spreadOffset = (k - (shotsPerClaw - 1) * 0.5f) * 0.16f - clawSign * 0.06f
                            val angle = aim + spreadOffset
                            val isHeavy = k == shotsPerClaw / 2
                            projectiles += Projectile(
                                x = cx,
                                y = cy,
                                vx = sin(angle) * 315f,
                                vy = cos(angle) * 315f,
                                fromPlayer = false,
                                kind = if (isHeavy) ProjectileKind.ENEMY_HEAVY else ProjectileKind.BOSS_BOUNCE,
                                damage = 1,
                                radius = if (isHeavy) 8f else 15f,
                                life = 5.5f,
                                bouncesRemaining = if (isHeavy) 0 else 2
                            )
                        }
                    }
                    val mortarTx = player.x.coerceIn(WorldCoords.ARENA_LEFT + 55f, WorldCoords.ARENA_RIGHT - 55f)
                    projectiles += Projectile(
                        x = b.x,
                        y = b.y - b.height * 0.35f,
                        vx = (mortarTx - b.x) / 1.45f,
                        vy = 180f,
                        fromPlayer = false,
                        kind = ProjectileKind.BOSS_MORTAR,
                        damage = 1,
                        radius = 9f,
                        life = 4.5f,
                        targetX = mortarTx,
                        targetY = WorldCoords.PLAYER_Y,
                        blastRadius = 72f
                    )
                    if (b.weaponTier > 0) {
                        projectiles += Projectile(
                            x = b.x,
                            y = b.y + b.height * 0.45f,
                            vx = 0f,
                            vy = 110f,
                            fromPlayer = false,
                            kind = ProjectileKind.BOSS_MINE,
                            damage = 1,
                            radius = 16f,
                            life = 4.5f,
                            splitTimer = 1.75f,
                            blastRadius = 78f
                        )
                    }
                    emitSound(SoundEvent.BOSS_WARNING)
                }
            }
            BossArchetype.HYDRA_CARRIER -> {
                b.specialTimer -= dt
                if (b.specialTimer <= 0f) {
                    b.specialTimer = when {
                        b.phase >= 3 -> 3.5f
                        b.phase == 2 -> 4.2f
                        else -> 5.2f
                    }
                    b.attackTelegraphTimer = 0.35f
                    if (enemies.size < 7) {
                        val dirs = if (b.phase >= 2) listOf(-1f, 0f, 1f) else listOf(-1f, 1f)
                        for (dir in dirs) {
                            if (enemies.size >= 7) break
                            enemies += Enemy(
                                id = ++entityIdSeq,
                                type = EnemyType.MINI_DRONE,
                                x = (b.x + dir * 70f).coerceIn(WorldCoords.ARENA_LEFT + 28f, WorldCoords.ARENA_RIGHT - 28f),
                                y = b.y + b.height * 0.48f,
                                homeX = b.x + dir * 70f,
                                homeY = b.y + 80f,
                                hp = 1,
                                maxHp = 1,
                                state = EnemyState.DIVING,
                                divePhase = if (dir > 0f) 0f else if (dir < 0f) 3.14f else 1.57f
                            )
                        }
                    }
                    for (side in listOf(-1f, 1f)) {
                        val sx = b.x + side * 66f
                        val sy = b.y + 24f
                        projectiles += Projectile(
                            x = sx,
                            y = sy,
                            vx = side * 105f,
                            vy = 190f,
                            fromPlayer = false,
                            kind = ProjectileKind.BOSS_HOMING,
                            damage = 1,
                            radius = 9f,
                            life = 5.5f,
                            homingTimer = 1.85f + b.weaponTier * 0.25f
                        )
                    }
                    if (b.weaponTier > 0) {
                        val aim = atan2(player.x - b.x, (player.y - b.y).coerceAtLeast(150f))
                        projectiles += Projectile(
                            x = b.x, y = b.y + b.height * 0.45f,
                            vx = sin(aim) * 285f, vy = cos(aim) * 285f,
                            fromPlayer = false, kind = ProjectileKind.BOSS_SPLIT_ORB, damage = 1, radius = 9f,
                            life = 4.5f, splitTimer = 0.72f
                        )
                    }
                }
            }
            BossArchetype.QUANTUM_PHANTOM -> {
                if (b.blinkTelegraphTimer > 0f) {
                    b.blinkTelegraphTimer -= dt
                    if (b.blinkTelegraphTimer <= 0f) {
                        spawnBurst(b.x, b.y, 18, profile.selectedTheme.bossNeonArgb, 260f)
                        shockwaves += Shockwave(
                            x = b.x, y = b.y, radius = 14f, maxRadius = 180f,
                            life = 0.32f, maxLife = 0.32f, colorArgb = 0xFFC75BFFL
                        )
                        b.x = b.blinkTargetX
                        spawnBurst(b.x, b.y, 18, profile.selectedTheme.primaryNeonArgb, 260f)
                        shockwaves += Shockwave(
                            x = b.x, y = b.y, radius = 14f, maxRadius = 180f,
                            life = 0.32f, maxLife = 0.32f, colorArgb = 0xFF00F0FFL
                        )
                        val offsets = if (b.phase >= 2) {
                            listOf(-0.32f, -0.16f, 0f, 0.16f, 0.32f)
                        } else {
                            listOf(-0.22f, 0f, 0.22f)
                        }
                        val dx = player.x - b.x
                        val dy = (player.y - b.y).coerceAtLeast(150f)
                        val aim = atan2(dx, dy)
                        offsets.forEachIndexed { idx, offset ->
                            val angle = aim + offset
                            val isSplitOrb = idx == offsets.size / 2 || (b.phase >= 2 && (idx == 0 || idx == offsets.lastIndex))
                            projectiles += Projectile(
                                x = b.x,
                                y = b.y + b.height * 0.45f,
                                vx = sin(angle) * if (isSplitOrb) 280f else 335f,
                                vy = cos(angle) * if (isSplitOrb) 280f else 335f,
                                fromPlayer = false,
                                kind = if (isSplitOrb) ProjectileKind.BOSS_SPLIT_ORB else ProjectileKind.BOSS_SHARD,
                                damage = 1,
                                radius = if (isSplitOrb) 9f else 6f,
                                life = 4.5f,
                                splitTimer = if (isSplitOrb) 0.70f else 0f
                            )
                        }
                        for (flank in listOf(-1f, 1f)) {
                            val angle = aim + flank * 0.45f
                            projectiles += Projectile(
                                x = b.x + flank * 58f, y = b.y + 18f,
                                vx = sin(angle) * 320f, vy = cos(angle) * 320f,
                                fromPlayer = false, kind = ProjectileKind.BOSS_SHARD, damage = 1, radius = 6f
                            )
                        }
                        if (b.weaponTier > 0) {
                            projectiles += Projectile(
                                x = b.x, y = b.y + 24f,
                                vx = 0f, vy = 195f,
                                fromPlayer = false, kind = ProjectileKind.BOSS_HOMING, damage = 1, radius = 9f,
                                life = 5.5f, homingTimer = 1.75f
                            )
                        }
                    }
                } else {
                    b.specialTimer -= dt
                    if (b.specialTimer <= 0f && b.laserState == BossLaserState.IDLE) {
                        b.specialTimer = when {
                            b.phase >= 3 -> 2.8f
                            b.phase == 2 -> 3.4f
                            else -> 4.6f
                        }
                        b.blinkTelegraphTimer = 0.68f
                        b.attackTelegraphTimer = 0.68f
                        val halfW = b.width * 0.5f + 32f
                        val minX = WorldCoords.ARENA_LEFT + halfW
                        val maxX = WorldCoords.ARENA_RIGHT - halfW
                        b.blinkTargetX = if (b.x > WorldCoords.WORLD_W * 0.5f) {
                            minX + rng.nextFloat() * 180f
                        } else {
                            maxX - rng.nextFloat() * 180f
                        }.coerceIn(minX, maxX)
                    }
                }
            }
            BossArchetype.OMEGA_INVADER -> {
                b.specialTimer -= dt
                if (b.specialTimer <= 0f) {
                    b.specialTimer = when {
                        b.phase >= 3 -> 1.85f
                        b.phase == 2 -> 2.4f
                        else -> 3.1f
                    }
                    b.attackTelegraphTimer = 0.35f
                    b.spiralAngle += 0.48f
                    val armCount = when {
                        b.phase >= 3 -> 8
                        b.phase == 2 -> 6
                        else -> 4
                    }
                    for (i in 0 until armCount) {
                        val frac = i.toFloat() / armCount.toFloat()
                        val sweep = (frac - 0.5f) * 2.2f + sin(b.spiralAngle) * 0.38f
                        projectiles += Projectile(
                            x = b.x + sin(sweep) * 36f,
                            y = b.y + b.height * 0.42f,
                            vx = sin(sweep) * 305f,
                            vy = cos(sweep) * 305f,
                            fromPlayer = false,
                            kind = ProjectileKind.BOSS_ORB,
                            damage = 1,
                            radius = 6.5f
                        )
                    }
                    if (b.phase >= 2 && enemies.size < 6) {
                        for (dir in listOf(-1f, 1f)) {
                            enemies += Enemy(
                                id = ++entityIdSeq,
                                type = EnemyType.MINI_DRONE,
                                x = (b.x + dir * 92f).coerceIn(WorldCoords.ARENA_LEFT + 28f, WorldCoords.ARENA_RIGHT - 28f),
                                y = b.y + b.height * 0.48f,
                                homeX = b.x + dir * 92f,
                                homeY = b.y + 84f,
                                hp = 1,
                                maxHp = 1,
                                state = EnemyState.DIVING,
                                divePhase = if (dir > 0f) 0f else 3.14f
                            )
                        }
                    }
                    if (b.phase >= 3) {
                        for (dir in listOf(-1f, 1f)) {
                            projectiles += Projectile(
                                x = (b.x + dir * 118f).coerceIn(WorldCoords.ARENA_LEFT + 30f, WorldCoords.ARENA_RIGHT - 30f),
                                y = b.y + b.height * 0.42f,
                                vx = dir * 24f,
                                vy = 115f,
                                fromPlayer = false,
                                kind = ProjectileKind.BOSS_MINE,
                                damage = 1,
                                radius = 10f,
                                life = 4.5f,
                                splitTimer = 1.55f
                            )
                        }
                    }
                    emitSound(SoundEvent.BOSS_WARNING)
                }
            }
        }
    }

    private fun updateProjectiles(dt: Float) {
        if (projectiles.isEmpty()) return
        val removed = BooleanArray(projectiles.size)
        val spawnedProjectiles = mutableListOf<Projectile>()
        val isClassic = mode == GameMode.CLASSIC_1978

        // Pass 1: Move projectiles, execute special projectile physics, and handle bounds
        for (i in projectiles.indices) {
            val p = projectiles[i]
            p.age += dt
            p.life -= dt
            if (p.life <= 0f) {
                removed[i] = true
                continue
            }

            if (p.fromPlayer && p.kind == ProjectileKind.PLAYER_MISSILE) {
                steerMissile(p, dt)
            }

            when (p.kind) {
                ProjectileKind.BOSS_WAVE_BOLT -> {
                    val waveVx = cos(p.age * p.waveFreq + p.wavePhase) * p.waveAmp
                    p.x += (p.vx + waveVx) * dt
                    p.y += p.vy * dt
                }
                ProjectileKind.BOSS_MINE -> {
                    p.vy *= (1f - dt * 0.7f).coerceAtLeast(0.4f)
                    p.x += p.vx * dt
                    p.y += p.vy * dt
                    p.splitTimer -= dt
                    if (p.splitTimer <= 0f) {
                        removed[i] = true
                        val blastR = p.blastRadius.coerceAtLeast(78f)
                        detonateAreaHazard(p.x, p.y, blastR, 0xFFFF4D6DL)
                        val shards = if ((boss?.weaponTier ?: 0) > 0) 8 else 6
                        for (s in 0 until shards) {
                            val angle = (s.toFloat() / shards.toFloat()) * (2f * PI).toFloat()
                            spawnedProjectiles += Projectile(
                                x = p.x,
                                y = p.y,
                                vx = cos(angle) * 270f,
                                vy = sin(angle) * 270f,
                                fromPlayer = false,
                                kind = ProjectileKind.ENEMY_PLASMA,
                                damage = 1,
                                radius = 5f,
                                life = 3.2f
                            )
                        }
                        continue
                    }
                }
                ProjectileKind.BOSS_BOUNCE -> {
                    p.x += p.vx * dt
                    p.y += p.vy * dt
                    val minX = WorldCoords.ARENA_LEFT + p.radius
                    val maxX = WorldCoords.ARENA_RIGHT - p.radius
                    if (p.bouncesRemaining > 0 && (p.x <= minX || p.x >= maxX)) {
                        p.x = p.x.coerceIn(minX, maxX)
                        p.vx = -p.vx
                        p.bouncesRemaining -= 1
                        spawnBurst(p.x, p.y, 6, 0xFFFFB000L, 140f)
                        emitSound(SoundEvent.SHOT_CLASH)
                    }
                }
                ProjectileKind.BOSS_HOMING -> {
                    if (p.homingTimer > 0f) {
                        p.homingTimer -= dt
                        val desired = atan2(player.y - p.y, player.x - p.x)
                        val current = atan2(p.vy, p.vx)
                        val rawDiff = desired - current
                        val diff = atan2(sin(rawDiff), cos(rawDiff))
                        if (diff.isFinite()) {
                            val turn = diff.coerceIn(-1.85f * dt, 1.85f * dt)
                            val newAngle = current + turn
                            val speed = 255f
                            p.vx = cos(newAngle) * speed
                            p.vy = sin(newAngle) * speed
                        }
                    }
                    p.x += p.vx * dt
                    p.y += p.vy * dt
                    if (((p.age * 16f).toInt() != ((p.age - dt) * 16f).toInt())) {
                        particles += Particle(
                            x = p.x,
                            y = p.y,
                            vx = -p.vx * 0.14f,
                            vy = -p.vy * 0.14f,
                            life = 0.22f,
                            maxLife = 0.22f,
                            size = 2.6f,
                            colorArgb = 0xFFFF3DF0L
                        )
                    }
                }
                ProjectileKind.BOSS_BOMB -> {
                    p.vy = (p.vy + 135f * dt).coerceAtMost(480f)
                    p.x += p.vx * dt
                    p.y += p.vy * dt
                }
                ProjectileKind.BOSS_MORTAR -> {
                    p.vy = (p.vy + 290f * dt).coerceAtMost(540f)
                    p.x += p.vx * dt
                    p.y += p.vy * dt
                    if (p.y >= p.targetY) {
                        removed[i] = true
                        detonateAreaHazard(p.x, p.targetY, p.blastRadius.coerceAtLeast(72f), 0xFFFFB000L)
                        continue
                    }
                }
                ProjectileKind.BOSS_FLAME -> {
                    p.vx *= (1f - dt * 0.4f).coerceAtLeast(0.5f)
                    p.vy *= (1f - dt * 0.3f).coerceAtLeast(0.6f)
                    p.x += p.vx * dt
                    p.y += p.vy * dt
                    if (rng.nextFloat() < 0.18f) {
                        particles += Particle(
                            x = p.x,
                            y = p.y,
                            vx = (rng.nextFloat() - 0.5f) * 60f,
                            vy = -25f,
                            life = 0.20f,
                            maxLife = 0.20f,
                            size = 2.8f,
                            colorArgb = 0xFFFFB02EL
                        )
                    }
                }
                ProjectileKind.BOSS_SPLIT_ORB -> {
                    p.x += p.vx * dt
                    p.y += p.vy * dt
                    p.splitTimer -= dt
                    if (p.splitTimer <= 0f) {
                        removed[i] = true
                        spawnBurst(p.x, p.y, 10, 0xFFC75BFFL, 180f)
                        val baseAngle = atan2(p.vx, p.vy)
                        for (offset in listOf(-0.52f, -0.17f, 0.17f, 0.52f)) {
                            val a = baseAngle + offset
                            spawnedProjectiles += Projectile(
                                x = p.x,
                                y = p.y,
                                vx = sin(a) * 350f,
                                vy = cos(a) * 350f,
                                fromPlayer = false,
                                kind = ProjectileKind.BOSS_SHARD,
                                damage = 1,
                                radius = 6f,
                                life = 3.5f
                            )
                        }
                        continue
                    }
                }
                else -> {
                    p.x += p.vx * dt
                    p.y += p.vy * dt
                }
            }

            if (isClassic && p.fromPlayer && p.y <= WorldCoords.ARENA_TOP) {
                spawnBurst(p.x, WorldCoords.ARENA_TOP, 5, 0xFFFF2A3CL, 110f)
                removed[i] = true
                continue
            }

            if (p.x < WorldCoords.ARENA_LEFT - 20f || p.x > WorldCoords.ARENA_RIGHT + 20f ||
                p.y < -30f || p.y > WorldCoords.WORLD_H + 30f
            ) {
                removed[i] = true
            }
        }

        // Pass 2: Mid-air player-vs-enemy projectile interception
        for (i in projectiles.indices) {
            if (removed[i]) continue
            val p = projectiles[i]
            if (!p.fromPlayer) continue
            for (j in projectiles.indices) {
                if (removed[j]) continue
                val other = projectiles[j]
                if (other.fromPlayer || !isInterceptableEnemyProjectile(other.kind)) continue
                if (hypot(p.x - other.x, p.y - other.y) <= p.radius + other.radius + 4f) {
                    removed[j] = true
                    val isHeavyHazard = other.kind == ProjectileKind.BOSS_MINE || other.kind == ProjectileKind.BOSS_HOMING
                    if (isHeavyHazard) {
                        addScore(40)
                        player.empCharge = (player.empCharge + 0.025f * profile.upgrades.empChargeMultiplier())
                            .coerceAtMost(1f)
                    }
                    spawnBurst(
                        (p.x + other.x) * 0.5f,
                        (p.y + other.y) * 0.5f,
                        if (isHeavyHazard) 10 else 6,
                        if (other.kind == ProjectileKind.BOSS_HOMING) 0xFFFF3DF0L else 0xFFFFFFFFL,
                        if (isHeavyHazard) 190f else 140f
                    )
                    emitSound(SoundEvent.SHOT_CLASH)
                    p.pierceRemaining -= 1
                    if (p.pierceRemaining <= 0) {
                        removed[i] = true
                        break
                    }
                }
            }
        }

        // Pass 3: Bunkers, player, UFO, enemies, boss
        for (i in projectiles.indices) {
            if (removed[i]) continue
            val p = projectiles[i]

            if (!p.fromPlayer) {
                var blockedByBunker = false
                for (b in bunkers) {
                    if (b.hitTestAndErode(p.x, p.y, p.radius + 7f, p.damage)) {
                        blockedByBunker = true
                        if (p.kind == ProjectileKind.BOSS_MORTAR) {
                            detonateAreaHazard(p.x, p.y, p.blastRadius.coerceAtLeast(72f), 0xFFFFB000L)
                        } else {
                            emitSound(SoundEvent.BUNKER_HIT)
                            spawnBurst(p.x, p.y, 4, profile.selectedTheme.shieldNeonArgb, 110f)
                        }
                        break
                    }
                }
                if (blockedByBunker) {
                    removed[i] = true
                    continue
                }

                if (player.invulnTimer <= 0f &&
                    hypot(p.x - player.x, p.y - player.y) <= player.radius * 0.62f + p.radius * 0.85f
                ) {
                    damagePlayer()
                    removed[i] = true
                }
                continue
            }

            val ownBunkerBlocks = isClassic ||
                (profile.difficulty.ownBunkerBlocksPlayerShots && p.kind != ProjectileKind.PLAYER_RAILGUN)
            if (ownBunkerBlocks) {
                var hitOwnBunker = false
                for (b in bunkers) {
                    val blast = if (isClassic) 6.5f else p.radius + 3.5f
                    if (b.hitTestAndErode(p.x, p.y, blast, 1)) {
                        hitOwnBunker = true
                        emitSound(SoundEvent.BUNKER_HIT)
                        spawnBurst(p.x, p.y, 3, profile.selectedTheme.shieldNeonArgb, 85f)
                        break
                    }
                }
                if (hitOwnBunker) {
                    removed[i] = true
                    continue
                }
            }

            // Player projectile vs UFO
            val currentUfo = ufo
            if (currentUfo != null && hypot(p.x - currentUfo.x, p.y - currentUfo.y) <= currentUfo.radius + p.radius) {
                currentUfo.hp -= p.damage
                currentUfo.hitFlash = 0.14f
                p.pierceRemaining -= 1
                if (currentUfo.hp <= 0) {
                    onUfoDestroyed(currentUfo)
                    ufo = null
                } else {
                    emitSound(SoundEvent.ENEMY_HIT)
                }
                if (p.pierceRemaining <= 0) {
                    removed[i] = true
                    continue
                }
            }

            // Player projectile vs Enemies
            var consumed = false
            val eIt = enemies.listIterator()
            while (eIt.hasNext()) {
                val e = eIt.next()
                if (e.id in p.hitEnemyIds) continue
                if (hypot(p.x - e.x, p.y - e.y) <= e.type.radius + p.radius) {
                    p.hitEnemyIds += e.id
                    p.pierceRemaining -= 1
                    val killed = applyDamageToEnemy(e, p.damage, p.kind == ProjectileKind.PLAYER_RAILGUN)
                    if (killed) {
                        eIt.remove()
                        onEnemyKilled(e, spawnSplitters = true)
                    }
                    if (p.pierceRemaining <= 0) {
                        consumed = true
                        break
                    }
                }
            }
            if (consumed) {
                removed[i] = true
                continue
            }

            // Player projectile vs Boss
            val activeBoss = boss
            if (activeBoss != null && -1 !in p.hitEnemyIds) {
                var hitBoss = false
                for (t in activeBoss.turrets) {
                    if (!t.isAlive) continue
                    val tx = activeBoss.x + t.offsetX
                    val ty = activeBoss.y + t.offsetY
                    if (hypot(p.x - tx, p.y - ty) <= 22f + p.radius) {
                        t.hp = (t.hp - p.damage).coerceAtLeast(0)
                        t.hitFlash = 0.12f
                        hitBoss = true
                        spawnBurst(p.x, p.y, 6, profile.selectedTheme.bossNeonArgb, 160f)
                        if (t.hp <= 0) {
                            addScore(350)
                            spawnBurst(tx, ty, 18, profile.selectedTheme.bossNeonArgb, 280f)
                            val turretDrops = listOf(
                                PowerUpType.WEAPON_SPREAD,
                                PowerUpType.WEAPON_RAILGUN,
                                PowerUpType.WEAPON_HOMING,
                                PowerUpType.WINGMAN,
                                PowerUpType.SHIELD_REPAIR
                            )
                            powerUps += PowerUp(
                                x = tx,
                                y = ty,
                                vy = 148f,
                                type = turretDrops[rng.nextInt(turretDrops.size)]
                            )
                            if (!activeBoss.hasActiveTurretShield) {
                                emitSound(SoundEvent.SHIELD_BREAK)
                                showBanner("BOSS SHIELD DOWN — CORE EXPOSED!", 1.6f)
                                floatingTexts += FloatingText(activeBoss.x, activeBoss.y + 18f, "CORE EXPOSED!", 1.1f, 1.1f, 0xFF00F0FFL)
                            } else {
                                floatingTexts += FloatingText(tx, ty, "TURRET DOWN", 0.9f, 0.9f, profile.selectedTheme.bossNeonArgb)
                                emitSound(SoundEvent.ENEMY_EXPLODE)
                            }
                        } else {
                            emitSound(SoundEvent.ENEMY_HIT)
                        }
                        break
                    }
                }
                if (!hitBoss &&
                    abs(p.x - activeBoss.x) <= activeBoss.width * 0.48f + p.radius &&
                    abs(p.y - activeBoss.y) <= activeBoss.height * 0.48f + p.radius
                ) {
                    damageBoss(activeBoss, p.x, p.y, p.damage)
                    hitBoss = true
                }
                if (hitBoss) {
                    p.hitEnemyIds += -1
                    p.pierceRemaining -= 1
                    if (p.pierceRemaining <= 0) {
                        removed[i] = true
                        continue
                    }
                }
            }
        }

        for (i in projectiles.indices.reversed()) {
            if (removed[i]) projectiles.removeAt(i)
        }
        if (spawnedProjectiles.isNotEmpty()) {
            projectiles.addAll(spawnedProjectiles)
        }
    }

    private fun detonateAreaHazard(hx: Float, hy: Float, blastRadius: Float, colorArgb: Long) {
        emitSound(SoundEvent.ENEMY_EXPLODE)
        spawnBurst(hx, hy, 14, colorArgb, 230f)
        shockwaves += Shockwave(
            x = hx,
            y = hy,
            radius = 10f,
            maxRadius = blastRadius,
            life = 0.28f,
            maxLife = 0.28f,
            colorArgb = colorArgb
        )
        for (b in bunkers) {
            b.erodeAt(hx, hy, blastRadius * 0.72f, 1)
        }
        if (player.invulnTimer <= 0f && hypot(player.x - hx, player.y - hy) <= blastRadius * 0.85f) {
            damagePlayer()
        }
    }

    private fun isInterceptableEnemyProjectile(kind: ProjectileKind): Boolean = when (kind) {
        ProjectileKind.ENEMY_PLASMA,
        ProjectileKind.ENEMY_SQUIGGLY,
        ProjectileKind.ENEMY_PLUNGER,
        ProjectileKind.ENEMY_ROLLING,
        ProjectileKind.BOSS_MINE,
        ProjectileKind.BOSS_HOMING -> true
        else -> false
    }

    private fun steerMissile(p: Projectile, dt: Float) {
        var targetX = boss?.x
        var targetY = boss?.y
        var bestDist = Float.MAX_VALUE
        for (e in enemies) {
            val d = hypot(e.x - p.x, e.y - p.y)
            if (d < bestDist) {
                bestDist = d
                targetX = e.x
                targetY = e.y
            }
        }
        if (targetX != null && targetY != null) {
            val desired = atan2(targetY - p.y, targetX - p.x)
            val current = atan2(p.vy, p.vx)
            val rawDiff = desired - current
            val diff = atan2(sin(rawDiff), cos(rawDiff))
            if (!diff.isFinite()) return
            val turn = diff.coerceIn(-5.8f * dt, 5.8f * dt)
            val newAngle = current + turn
            val speed = 690f
            p.vx = cos(newAngle) * speed
            p.vy = sin(newAngle) * speed
        }
    }

    private fun applyDamageToEnemy(e: Enemy, damage: Int, ignoreShield: Boolean): Boolean {
        if (!ignoreShield && e.frontShieldHp > 0) {
            e.frontShieldHp = (e.frontShieldHp - damage).coerceAtLeast(0)
            e.hitFlashTimer = 0.1f
            if (e.frontShieldHp == 0) {
                emitSound(SoundEvent.SHIELD_BREAK)
                spawnBurst(e.x, e.y + 12f, 10, profile.selectedTheme.shieldNeonArgb, 180f)
            } else {
                emitSound(SoundEvent.SHIELD_BLOCK)
                spawnBurst(e.x, e.y + 12f, 4, profile.selectedTheme.shieldNeonArgb, 100f)
            }
            return false
        }
        e.hp -= damage
        e.hitFlashTimer = 0.11f
        if (e.hp > 0) {
            emitSound(SoundEvent.ENEMY_HIT)
            return false
        }
        return true
    }

    private fun onEnemyKilled(
        e: Enemy,
        spawnSplitters: Boolean,
        grantsEmpCharge: Boolean = true
    ) {
        val isClassic = mode == GameMode.CLASSIC_1978
        if (isClassic) {
            combo = 1
            comboTimer = 0f
            addScore(e.type.scoreValue)
            emitSound(SoundEvent.ENEMY_EXPLODE)
            emitHaptic(HapticEvent.ENEMY_KILL)
            val expColor = if (e.y >= WorldCoords.BUNKER_Y - 68f) 0xFF33FF55L else 0xFFF5FFF8L
            explosions += PixelExplosion(e.x, e.y, 0.17f, 0.17f, expColor)
            return
        }

        combo = (combo + 1).coerceAtMost(8)
        comboTimer = COMBO_WINDOW_SEC
        val pts = addScore(e.type.scoreValue)
        if (grantsEmpCharge) {
            player.empCharge = (player.empCharge + 0.038f * profile.upgrades.empChargeMultiplier()).coerceAtMost(1f)
        }
        shakeTrauma = (shakeTrauma + 0.14f).coerceAtMost(1f)

        emitSound(SoundEvent.ENEMY_EXPLODE)
        emitHaptic(HapticEvent.ENEMY_KILL)
        explosions += PixelExplosion(e.x, e.y, 0.16f, 0.16f, profile.selectedTheme.secondaryNeonArgb)
        spawnBurst(e.x, e.y, 14, profile.selectedTheme.secondaryNeonArgb, 240f)
        floatingTexts += FloatingText(e.x, e.y - 8f, "+$pts", 0.7f, 0.7f, profile.selectedTheme.primaryNeonArgb)

        if (spawnSplitters && e.type == EnemyType.SPLITTER) {
            for (dir in listOf(-1f, 1f)) {
                val mini = Enemy(
                    id = ++entityIdSeq,
                    type = EnemyType.MINI_DRONE,
                    x = (e.x + dir * 24f).coerceIn(WorldCoords.ARENA_LEFT + 20f, WorldCoords.ARENA_RIGHT - 20f),
                    y = e.y + 10f,
                    homeX = (e.homeX + dir * 24f).coerceIn(WorldCoords.ARENA_LEFT + 20f, WorldCoords.ARENA_RIGHT - 20f),
                    homeY = e.homeY + 10f,
                    hp = 1,
                    maxHp = 1,
                    state = EnemyState.DIVING
                )
                pendingEnemiesToAdd += mini
            }
        }

        // Drops: Star Core or rarer Weapon Module (UFO remains primary weapon source)
        val roll = rng.nextFloat()
        val dropChance = profile.difficulty.weaponDropChance
        if (roll < dropChance) {
            val moduleTypes = listOf(
                PowerUpType.WEAPON_SPREAD,
                PowerUpType.WEAPON_RAILGUN,
                PowerUpType.WEAPON_HOMING,
                PowerUpType.WINGMAN,
                PowerUpType.SHIELD_REPAIR
            )
            val chosen = moduleTypes[rng.nextInt(moduleTypes.size)]
            powerUps += PowerUp(x = e.x, y = e.y, vy = 145f, type = chosen)
        } else if (roll < dropChance + 0.25f) {
            powerUps += PowerUp(x = e.x, y = e.y, vy = 155f, type = PowerUpType.STAR_CORE, value = 3 + sector)
        }
    }

    private fun onUfoDestroyed(u: Ufo) {
        emitSound(SoundEvent.UFO_LOOP_STOP)
        emitSound(SoundEvent.UFO_EXPLODE)
        explosions += PixelExplosion(u.x, u.y, 0.36f, 0.36f, 0xFFFF2A3CL, isUfo = true)
        if (mode == GameMode.CLASSIC_1978) {
            val idx = (classicShotsFired - 1).coerceAtLeast(0) % CLASSIC_UFO_SCORES.size
            val mysteryPts = CLASSIC_UFO_SCORES[idx]
            addScore(mysteryPts)
            hitStopTimer = 0.03f
            shakeTrauma = (shakeTrauma + 0.24f).coerceAtMost(1f)
            emitHaptic(HapticEvent.POWERUP)
            spawnBurst(u.x, u.y, 14, 0xFFFF2A3CL, 230f)
            floatingTexts += FloatingText(u.x, u.y, "$mysteryPts", 1.15f, 1.15f, 0xFFFF2A3CL)
            return
        }
        val pts = addScore(550)
        hitStopTimer = 0.035f
        shakeTrauma = (shakeTrauma + 0.32f).coerceAtMost(1f)
        emitHaptic(HapticEvent.POWERUP)
        spawnBurst(u.x, u.y, 22, 0xFFFFE066L, 290f)
        floatingTexts += FloatingText(u.x, u.y, "UFO +$pts", 1.0f, 1.0f, 0xFFFFE066L)
        val dropPool = listOf(
            PowerUpType.WEAPON_RAILGUN,
            PowerUpType.WEAPON_SPREAD,
            PowerUpType.WEAPON_HOMING,
            PowerUpType.WINGMAN
        )
        powerUps += PowerUp(x = u.x, y = u.y, vy = 150f, type = dropPool[rng.nextInt(dropPool.size)])
        powerUps += PowerUp(x = u.x + 18f, y = u.y, vy = 165f, type = PowerUpType.STAR_CORE, value = 12 + sector * 3)
    }

    private fun damageBoss(b: Boss, hitX: Float, hitY: Float, damage: Int, bypassShield: Boolean = false) {
        val effectiveDamage = if (b.hasActiveTurretShield && !bypassShield) {
            b.shieldAbsorbCounter += 1
            val every = profile.difficulty.bossShieldAbsorbEvery.coerceAtLeast(1)
            if (b.shieldAbsorbCounter % every != 0) {
                b.shieldPulseTimer = 0.28f
                emitSound(SoundEvent.SHIELD_BLOCK)
                spawnBurst(hitX, hitY, 5, 0xFF00F0FFL, 140f)
                return
            }
            1
        } else {
            damage
        }
        b.coreHp = (b.coreHp - effectiveDamage).coerceAtLeast(0)
        b.hitFlashTimer = 0.1f
        player.empCharge = (player.empCharge + 0.020f * profile.upgrades.empChargeMultiplier()).coerceAtMost(1f)
        spawnBurst(hitX, hitY, 5, profile.selectedTheme.bossNeonArgb, 150f)

        if (b.coreHp <= 0) {
            val pts = addScore(2500 * sector)
            hitStopTimer = 0.08f
            shakeTrauma = 1f
            emitSound(SoundEvent.BOSS_EXPLODE)
            emitHaptic(HapticEvent.BOSS_EXPLODE)
            explosions += PixelExplosion(b.x, b.y, 0.45f, 0.45f, profile.selectedTheme.bossNeonArgb, isUfo = true)
            for (t in b.turrets) {
                val tx = b.x + t.offsetX
                val ty = b.y + t.offsetY
                explosions += PixelExplosion(tx, ty, 0.35f, 0.35f, 0xFFFFE066L)
                spawnBurst(tx, ty, 12, 0xFFFFE066L, 260f)
            }
            spawnBurst(b.x, b.y, 52, profile.selectedTheme.bossNeonArgb, 400f)
            shockwaves += Shockwave(
                x = b.x, y = b.y, radius = 24f, maxRadius = 620f,
                life = 0.65f, maxLife = 0.65f,
                colorArgb = profile.selectedTheme.bossNeonArgb
            )
            shockwaves += Shockwave(
                x = b.x, y = b.y, radius = 12f, maxRadius = 420f,
                life = 0.48f, maxLife = 0.48f,
                colorArgb = 0xFFFFE066L
            )
            floatingTexts += FloatingText(b.x, b.y, "${b.name} DESTROYED +$pts", 1.4f, 1.4f, 0xFFFFE066L)
            runStarCores += 35 + sector * 15
            boss = null
            pendingClearBossDrones = true
            pendingClearEnemyProjectiles = true
        } else {
            emitSound(SoundEvent.ENEMY_HIT)
        }
    }

    private fun flushDeferredMutations() {
        if (pendingClearBossDrones) {
            pendingClearBossDrones = false
            enemies.removeAll { it.type == EnemyType.MINI_DRONE }
        }
        if (pendingEnemiesToAdd.isNotEmpty()) {
            enemies.addAll(pendingEnemiesToAdd)
            pendingEnemiesToAdd.clear()
        }
        if (pendingClearEnemyProjectiles) {
            pendingClearEnemyProjectiles = false
            projectiles.removeAll { !it.fromPlayer }
        }
        if (pendingClearLowerEnemyProjectiles) {
            pendingClearLowerEnemyProjectiles = false
            projectiles.removeAll { !it.fromPlayer && it.y > WorldCoords.BUNKER_Y - 40f }
        }
    }

    private fun updatePowerUps(dt: Float) {
        val magnetDist = profile.upgrades.magnetRadius()
        val it = powerUps.iterator()
        while (it.hasNext()) {
            val pu = it.next()
            val dist = hypot(player.x - pu.x, player.y - pu.y)
            if (dist < magnetDist && dist > 1f) {
                val pull = 440f * dt
                pu.x += ((player.x - pu.x) / dist) * pull
                pu.y += ((player.y - pu.y) / dist) * pull
            } else {
                pu.y += pu.vy * dt
            }

            if (hypot(player.x - pu.x, player.y - pu.y) <= player.radius + pu.radius + 6f) {
                applyPowerUp(pu)
                it.remove()
                continue
            }
            if (pu.y > WorldCoords.WORLD_H + 30f) {
                it.remove()
            }
        }
    }

    private fun applyPowerUp(pu: PowerUp) {
        when (pu.type) {
            PowerUpType.STAR_CORE -> {
                runStarCores += pu.value
                emitSound(SoundEvent.STAR_CORE)
                floatingTexts += FloatingText(pu.x, pu.y - 10f, "+${pu.value} CORES", 0.7f, 0.7f, pu.type.accentArgb)
            }
            PowerUpType.WEAPON_SPREAD -> {
                player.weapon = WeaponType.SPREAD_VULCAN
                player.weaponTimer = player.weaponMaxDuration * profile.difficulty.weaponDurationMult
                emitSound(SoundEvent.POWERUP)
                emitHaptic(HapticEvent.POWERUP)
                floatingTexts += FloatingText(pu.x, pu.y - 10f, "VULCAN ONLINE", 0.9f, 0.9f, pu.type.accentArgb)
            }
            PowerUpType.WEAPON_RAILGUN -> {
                player.weapon = WeaponType.PIERCING_RAILGUN
                player.weaponTimer = player.weaponMaxDuration * profile.difficulty.weaponDurationMult
                emitSound(SoundEvent.POWERUP)
                emitHaptic(HapticEvent.POWERUP)
                floatingTexts += FloatingText(pu.x, pu.y - 10f, "RAILGUN ONLINE", 0.9f, 0.9f, pu.type.accentArgb)
            }
            PowerUpType.WEAPON_HOMING -> {
                player.weapon = WeaponType.HOMING_MISSILES
                player.weaponTimer = player.weaponMaxDuration * profile.difficulty.weaponDurationMult
                emitSound(SoundEvent.POWERUP)
                emitHaptic(HapticEvent.POWERUP)
                floatingTexts += FloatingText(pu.x, pu.y - 10f, "SEEKERS ONLINE", 0.9f, 0.9f, pu.type.accentArgb)
            }
            PowerUpType.WINGMAN -> {
                player.wingmanTimer = 10f * profile.difficulty.weaponDurationMult
                emitSound(SoundEvent.POWERUP)
                emitHaptic(HapticEvent.POWERUP)
                floatingTexts += FloatingText(pu.x, pu.y - 10f, "WINGMAN DRONES", 0.9f, 0.9f, pu.type.accentArgb)
            }
            PowerUpType.SHIELD_REPAIR -> {
                if (player.lives < player.maxLives) {
                    player.lives += 1
                } else {
                    addScore(250)
                }
                emitSound(SoundEvent.POWERUP)
                emitHaptic(HapticEvent.POWERUP)
                floatingTexts += FloatingText(pu.x, pu.y - 10f, "HULL RESTORED", 0.9f, 0.9f, pu.type.accentArgb)
            }
        }
    }

    private fun damagePlayer() {
        if (player.invulnTimer > 0f) return
        player.lives -= 1
        player.invulnTimer = 1.55f
        combo = 1
        comboTimer = 0f
        shakeTrauma = (shakeTrauma + 0.72f).coerceAtMost(1f)
        hitStopTimer = 0.045f
        emitSound(SoundEvent.PLAYER_HIT)
        emitHaptic(HapticEvent.PLAYER_HIT)
        explosions += PixelExplosion(player.x, player.y, 0.45f, 0.45f, 0xFF38FF9CL, isPlayer = true)
        spawnBurst(player.x, player.y, 20, profile.selectedTheme.dangerNeonArgb, 260f)
        if (mode == GameMode.CLASSIC_1978) {
            pendingClearLowerEnemyProjectiles = true
            shockwaves += Shockwave(
                x = player.x,
                y = player.y,
                radius = 12f,
                maxRadius = 210f,
                life = 0.38f,
                maxLife = 0.38f,
                colorArgb = 0xFF38FF9CL
            )
        }

        if (player.lives <= 0) {
            player.lives = 0
            phase = GamePhase.GAME_OVER
            emitSound(SoundEvent.UFO_LOOP_STOP)
            emitSound(SoundEvent.GAME_OVER)
        }
    }

    private fun checkWaveCompletion() {
        if (enemies.isNotEmpty() || boss != null || pendingNextWave) return
        emitSound(SoundEvent.WAVE_CLEAR)
        if (mode == GameMode.CLASSIC_1978) {
            if (ufo != null) {
                ufo = null
                emitSound(SoundEvent.UFO_LOOP_STOP)
            }
            pendingNextWave = true
            waveTransitionTimer = 1.25f
            showBanner("WAVE $totalWave CLEARED", 1.15f)
            return
        }
        if (waveInSector < WaveDirector.WAVES_PER_LEVEL) {
            pendingNextWave = true
            waveTransitionTimer = 1.15f
            showBanner("WAVE $waveInSector CLEARED", 1.1f)
        } else {
            if (mode == GameMode.CAMPAIGN && sector == 5 && !campaignVictoryShown) {
                campaignVictoryShown = true
                phase = GamePhase.VICTORY
            } else {
                phase = GamePhase.SECTOR_CLEAR
            }
        }
    }

    private fun advanceWaveInternal() {
        waveInSector += 1
        totalWave += 1
        if (mode == GameMode.CLASSIC_1978) {
            rebuildBunkers()
        }
        spawnCurrentWave()
    }

    private fun updateEffects(dt: Float) {
        for (b in bunkers) {
            b.updateScorch(dt)
        }
        val pIt = particles.iterator()
        while (pIt.hasNext()) {
            val pt = pIt.next()
            pt.life -= dt
            if (pt.life <= 0f) {
                pIt.remove()
            } else {
                pt.x += pt.vx * dt
                pt.y += pt.vy * dt
                pt.vx *= (1f - dt * 2.1f).coerceAtLeast(0f)
                pt.vy *= (1f - dt * 2.1f).coerceAtLeast(0f)
            }
        }

        val sIt = shockwaves.iterator()
        while (sIt.hasNext()) {
            val sw = sIt.next()
            sw.life -= dt
            if (sw.life <= 0f) {
                sIt.remove()
            } else {
                val progress = 1f - (sw.life / sw.maxLife)
                sw.radius = sw.maxRadius * progress
            }
        }

        val tIt = floatingTexts.iterator()
        while (tIt.hasNext()) {
            val ft = tIt.next()
            ft.life -= dt
            if (ft.life <= 0f) {
                tIt.remove()
            } else {
                ft.y -= 36f * dt
            }
        }

        val eIt = explosions.iterator()
        while (eIt.hasNext()) {
            val ex = eIt.next()
            ex.life -= dt
            if (ex.life <= 0f) {
                eIt.remove()
            }
        }
    }

    private fun spawnBurst(x: Float, y: Float, count: Int, colorArgb: Long, maxSpeed: Float) {
        for (i in 0 until count) {
            val angle = rng.nextFloat() * (2f * PI).toFloat()
            val speed = maxSpeed * (0.28f + rng.nextFloat() * 0.72f)
            val life = 0.25f + rng.nextFloat() * 0.35f
            particles += Particle(
                x = x,
                y = y,
                vx = cos(angle) * speed,
                vy = sin(angle) * speed,
                life = life,
                maxLife = life,
                size = 2.2f + rng.nextFloat() * 3.4f,
                colorArgb = colorArgb
            )
        }
    }

    private fun addScore(basePoints: Int): Int {
        val gained = if (mode == GameMode.CLASSIC_1978) basePoints else basePoints * combo
        score += gained
        if (mode == GameMode.CLASSIC_1978 && !bonusLifeAwarded && score >= 1500) {
            bonusLifeAwarded = true
            player.lives = (player.lives + 1).coerceAtMost(player.maxLives)
            emitSound(SoundEvent.EXTRA_LIFE)
            showBanner("1UP! BONUS CANNON", 2.0f)
            floatingTexts += FloatingText(player.x, player.y - 36f, "1UP!", 1.4f, 1.4f, 0xFF33FF55L)
        }
        return gained
    }

    private fun showBanner(text: String, duration: Float) {
        bannerText = text
        bannerTimer = duration
    }

    private fun emitSound(event: SoundEvent) {
        if (soundQueue.size < 48) soundQueue.addLast(event)
    }

    private fun emitHaptic(event: HapticEvent) {
        if (hapticQueue.size < 24) hapticQueue.addLast(event)
    }

    companion object {
        private const val COMBO_WINDOW_SEC = 3.2f
        private val CLASSIC_UFO_SCORES = intArrayOf(
            100, 50, 50, 100, 150, 100, 100, 300, 100, 100, 100, 50, 150, 100, 50
        )
    }
}
