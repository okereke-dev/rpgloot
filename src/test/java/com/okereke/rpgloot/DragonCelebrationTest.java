package com.okereke.rpgloot;

import io.papermc.paper.event.block.DragonEggFormEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.boss.DragonBattle;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DragonCelebrationTest {
    @TempDir Path directory;

    @Test
    @SuppressWarnings("unchecked")
    void awardsTopDamageAndAnnouncesDifferentFinalHitterExactlyOnceAcrossReload() {
        var config = new YamlConfiguration();
        config.set("events.dragons-wake.celebration.enabled", true);
        config.set("events.dragons-wake.celebration.final-hit-bonus", true);
        config.set("events.dragons-wake.start", OffsetDateTime.now().minusHours(1).toString());
        config.set("events.dragons-wake.end", OffsetDateTime.now().plusHours(1).toString());
        config.set("events.dragons-wake.boss", "ender-dragon");
        RPGLootPlugin plugin = plugin(config);
        config.set("boss-raffle.ender-dragon.enabled", true);
        config.set("boss-raffle.ender-dragon.cooldown-hours", 24);
        config.set("events.dragons-wake.random-gear-per-fighter", true);
        var forge = mock(LootListener.class);
        when(plugin.getLootListener()).thenReturn(forge);
        var gear = mock(org.bukkit.inventory.ItemStack.class);
        when(forge.buildEventGear(any())).thenAnswer(call -> new BossRaffle.Prize(gear, call.getArgument(0), null));
        var scheduler = mock(BukkitScheduler.class);
        var world = mock(World.class);
        when(world.getUID()).thenReturn(UUID.randomUUID());
        var dragon = mock(EnderDragon.class);
        when(dragon.getUniqueId()).thenReturn(UUID.randomUUID());
        when(dragon.getWorld()).thenReturn(world);
        var battle = mock(DragonBattle.class);
        when(dragon.getDragonBattle()).thenReturn(battle);
        when(battle.getEnderDragon()).thenReturn(dragon);
        var block = mock(Block.class);
        when(block.getWorld()).thenReturn(world);
        when(block.getLocation()).thenReturn(new Location(world, 0, 64, 0));
        var egg = new DragonEggFormEvent(block, mock(org.bukkit.block.BlockState.class), battle);
        var top = player("Oak");
        var finalHit = player("Fern");
        when(world.getPlayers()).thenReturn(java.util.List.of(top, finalHit));
        for (Player fighter : java.util.List.of(top, finalHit)) {
            var inventory = mock(org.bukkit.inventory.PlayerInventory.class);
            when(fighter.getInventory()).thenReturn(inventory);
            when(fighter.hasPermission("rpgloot.boss.drops")).thenReturn(true);
            when(fighter.isOnline()).thenReturn(true);
            doReturn(new java.util.HashMap<>()).when(inventory).addItem(any(org.bukkit.inventory.ItemStack[].class));
        }
        var finalId = finalHit.getUniqueId();
        var messages = new java.util.ArrayList<Component>();

        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            bukkit.when(() -> Bukkit.getOnlinePlayers()).thenReturn(java.util.List.of());
            bukkit.when(() -> Bukkit.broadcast(any(Component.class))).thenAnswer(call -> {
                messages.add(call.getArgument(0));
                return 0;
            });
            bukkit.when(() -> Bukkit.getPlayer(finalId)).thenReturn(finalHit);
            var raffle = new BossRaffle(plugin, mock(PlayerStats.class));
            when(plugin.getBossRaffle()).thenReturn(raffle);
            var celebration = new DragonCelebration(plugin);
            when(plugin.getDragonCelebration()).thenReturn(celebration);
            assertEquals("ACTIVE", celebration.status());
            hit(celebration, dragon, top, 200, 140);
            hit(celebration, dragon, finalHit, 60, 100);
            assertTrue(raffle.run(dragon, "ender-dragon", rarity -> fail("Unexpected regular raffle")));
            celebration.onEgg(egg);
            assertTrue(egg.isCancelled());
            assertEquals("COMPLETED", celebration.status());

            var reloaded = new DragonCelebration(plugin);
            when(plugin.getDragonCelebration()).thenReturn(reloaded);
            egg.setCancelled(false);
            reloaded.onEgg(egg);
            assertTrue(egg.isCancelled());
            var reloadedRaffle = new BossRaffle(plugin, mock(PlayerStats.class));
            when(plugin.getBossRaffle()).thenReturn(reloadedRaffle);
            assertNull(reloadedRaffle.activeEvent("ender-dragon"));
            assertTrue(reloadedRaffle.run(dragon, "ender-dragon", rarity -> fail("Duplicate death generated gear")));
            verify(world).spawn(any(Location.class), eq(Firework.class), any(Consumer.class));

            var saved = YamlConfiguration.loadConfiguration(directory.resolve("dragon-celebration.yml").toFile());
            assertEquals(top.getUniqueId().toString(), saved.getString("award.winner"));
            assertEquals(140, saved.getDouble("award.damage"));
            assertEquals("Fern", saved.getString("award.final-hit"));
            assertFalse(saved.getBoolean("award.delivered"));
            assertEquals(2, messages.size());
            verify(top.getInventory()).addItem(gear);
            verify(finalHit.getInventory(), times(2)).addItem(gear);
            var rolls = org.mockito.ArgumentCaptor.forClass(Rarity.class);
            verify(forge, times(3)).buildEventGear(rolls.capture());
            assertTrue(rolls.getAllValues().stream().allMatch(rarity -> rarity == Rarity.HERO || rarity == Rarity.LEGENDARY));
            var plain = PlainTextComponentSerializer.plainText();
            assertTrue(plain.serialize(messages.get(0)).contains("Oak dealt the most damage and earned the Dragon Egg."));
            assertTrue(plain.serialize(messages.get(1)).contains("Final blow: Fern earned an extra Hero or Legendary gear piece."));
            for (Component message : messages) {
                String formatted = net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().serialize(message);
                assertTrue(formatted.contains("friendlyoaks:funciones"));
                assertFalse(formatted.contains("<bold>"));
                assertIconFontOnlyOnGlyph(message, null);
            }

            var rocket = mock(Firework.class);
            var tags = mock(PersistentDataContainer.class);
            when(rocket.getPersistentDataContainer()).thenReturn(tags);
            when(tags.has(any(org.bukkit.NamespacedKey.class), eq(PersistentDataType.BYTE))).thenReturn(true);
            var damage = mock(EntityDamageByEntityEvent.class);
            when(damage.getDamager()).thenReturn(rocket);
            celebration.preventFireworkDamage(damage);
            verify(damage).setCancelled(true);
        }
    }

    @Test
    void eachEligibleFighterGetsOneHeroOrLegendaryPieceAcrossDuplicateDeaths() {
        var config = new YamlConfiguration();
        config.set("boss-raffle.ender-dragon.enabled", true);
        config.set("boss-raffle.ender-dragon.cooldown-hours", 24);
        config.set("events.dragons-wake.start", OffsetDateTime.now().minusHours(1).toString());
        config.set("events.dragons-wake.end", OffsetDateTime.now().plusHours(1).toString());
        config.set("events.dragons-wake.random-gear-per-fighter", true);
        RPGLootPlugin plugin = plugin(config);
        var forge = mock(LootListener.class);
        when(plugin.getLootListener()).thenReturn(forge);
        var gear = mock(org.bukkit.inventory.ItemStack.class);
        when(forge.buildEventGear(any())).thenAnswer(call -> new BossRaffle.Prize(gear, call.getArgument(0), null));
        var world = mock(World.class);
        var dragon = mock(EnderDragon.class);
        when(dragon.getUniqueId()).thenReturn(UUID.randomUUID());
        when(dragon.getWorld()).thenReturn(world);
        var oak = player("Oak");
        var fern = player("Fern");
        var observer = player("Observer");
        when(observer.getGameMode()).thenReturn(org.bukkit.GameMode.SPECTATOR);
        when(world.getPlayers()).thenReturn(java.util.List.of(oak, fern, observer));
        for (Player fighter : java.util.List.of(oak, fern)) {
            var inventory = mock(org.bukkit.inventory.PlayerInventory.class);
            when(fighter.getInventory()).thenReturn(inventory);
            when(fighter.hasPermission("rpgloot.boss.drops")).thenReturn(true);
            when(fighter.isOnline()).thenReturn(true);
            doReturn(new java.util.HashMap<>()).when(inventory).addItem(any(org.bukkit.inventory.ItemStack[].class));
        }
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getOnlinePlayers).thenReturn(java.util.List.of());
            var lottery = new BossRaffle(plugin, mock(PlayerStats.class));
            assertTrue(lottery.run(dragon, "ender-dragon", rarity -> fail("The event must not use the regular draw")));
            assertTrue(lottery.run(dragon, "ender-dragon", rarity -> fail("The duplicate must not issue another prize")));
            for (Player fighter : java.util.List.of(oak, fern)) verify(fighter.getInventory()).addItem(gear);
            verify(observer, never()).getInventory();
            var rolls = org.mockito.ArgumentCaptor.forClass(Rarity.class);
            verify(forge, times(2)).buildEventGear(rolls.capture());
            assertTrue(rolls.getAllValues().stream().allMatch(rarity -> rarity == Rarity.HERO || rarity == Rarity.LEGENDARY));
        }
    }

    private void assertIconFontOnlyOnGlyph(Component component, net.kyori.adventure.key.Key inheritedFont) {
        var font = component.font() == null ? inheritedFont : component.font();
        if (net.kyori.adventure.key.Key.key("friendlyoaks:funciones").equals(font)
                && component instanceof net.kyori.adventure.text.TextComponent text
                && !text.content().isEmpty()) {
            assertTrue(text.content().equals("\uf389") || text.content().equals("\uf38f"), text.content());
        }
        component.children().forEach(child -> assertIconFontOnlyOnGlyph(child, font));
    }

    private RPGLootPlugin plugin(YamlConfiguration config) {
        var plugin = mock(RPGLootPlugin.class);
        when(plugin.getConfig()).thenReturn(config);
        when(plugin.getDataFolder()).thenReturn(directory.toFile());
        when(plugin.getLogger()).thenReturn(Logger.getLogger("DragonCelebrationTest"));
        when(plugin.namespace()).thenReturn("rpgloot");
        return plugin;
    }

    private Player player(String name) {
        var player = mock(Player.class);
        when(player.getName()).thenReturn(name);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        return player;
    }

    private void hit(DragonCelebration celebration, EnderDragon dragon, Player attacker, double health, double damage) {
        when(dragon.getHealth()).thenReturn(health);
        var source = mock(DamageSource.class);
        when(source.getCausingEntity()).thenReturn(attacker);
        var event = mock(EntityDamageEvent.class);
        when(event.getEntity()).thenReturn(dragon);
        when(event.getFinalDamage()).thenReturn(damage);
        when(event.getDamageSource()).thenReturn(source);
        celebration.onDamage(event);
    }
}
