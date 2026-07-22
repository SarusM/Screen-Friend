package dev.screenfriend.gametest;

import dev.screenfriend.config.ConfigIO;
import dev.screenfriend.config.FriendConfig;
import dev.screenfriend.core.Friend;
import dev.screenfriend.core.FriendManager;
import dev.screenfriend.core.behavior.BatHangBehavior;
import dev.screenfriend.core.behavior.DragHotbarBehavior;
import dev.screenfriend.core.behavior.MoveHudBarBehavior;
import dev.screenfriend.core.behavior.SitBehavior;
import dev.screenfriend.core.behavior.StealItemBehavior;
import dev.screenfriend.hud.HudOffsets;
import dev.screenfriend.hud.OffsetElement;
import dev.screenfriend.screen.ItemTheftController;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import org.lwjgl.glfw.GLFW;

/**
 * End-to-end in-game test of every friend ability, mirroring the README demo
 * checklist: summon → drag a HUD bar (and watch it slide home) → steal an
 * item and REALLY throw it (item entity appears in the world) → drag the
 * hotbar → Peaceful mode stops all pranks. Screenshots land in
 * run/clientGameTest/screenshots.
 */
public class ScreenFriendGameTest implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			world.getClientWorld().waitForChunksRender();
			ctx.waitTicks(20);

			// Speed the test up: short return cooldowns, no random pranks
			// interfering (we drive each behavior directly).
			ctx.runOnClient(minecraft -> {
				FriendConfig config = ConfigIO.get();
				config.hudReturnSeconds = 2;
				config.hotbarReturnSeconds = 2;
				config.aggressiveness = FriendConfig.Aggressiveness.PEACEFUL;
			});

			// --- 1. The friend auto-summons on join and renders on the HUD.
			assertThat(ctx.computeOnClient(minecraft -> FriendManager.isActive()),
					"friend should be active after joining a world");
			ctx.waitTicks(40); // let it wander a bit
			ctx.takeScreenshot("01_friend_on_hud");

			// --- 2. HUD bar theft: drag + automatic return.
			ctx.runOnClient(minecraft -> {
				Friend friend = FriendManager.first();
				MoveHudBarBehavior behavior = MoveHudBarBehavior.tryCreate(friend);
				assertThat(behavior != null, "a HUD bar should be grabbable");
				friend.setBehavior(behavior);
			});
			ctx.waitFor(minecraft -> anyBarDisplaced(), 20 * 30);
			ctx.waitTicks(25);
			ctx.takeScreenshot("02_bar_dragged");
			ctx.waitFor(minecraft -> allBarsHome(), 20 * 30);
			ctx.takeScreenshot("03_bar_returned");

			// --- 3. Item stealing: real THROW through the vanilla click path.
			world.getServer().runCommand("give FriendTester minecraft:cobblestone 64");
			ctx.waitTicks(10);
			ctx.getInput().pressKey(options -> options.keyInventory);
			ctx.waitForScreen(InventoryScreen.class);
			ctx.runOnClient(minecraft -> {
				StealItemBehavior behavior = StealItemBehavior.tryCreate(minecraft, FriendManager.first());
				assertThat(behavior != null, "the cobblestone should be stealable");
				FriendManager.first().setBehavior(behavior);
			});
			ctx.waitFor(minecraft -> ItemTheftController.isStealing(), 20 * 30);
			ctx.takeScreenshot("04_item_grabbed");
			ctx.waitFor(minecraft -> !ItemTheftController.isStealing(), 20 * 40);
			ctx.waitTicks(30); // server drops the stack, client receives the entity
			assertThat(ctx.computeOnClient(ScreenFriendGameTest::itemEntityInWorld),
					"a real item entity should exist in the world after the throw");
			assertThat(ctx.computeOnClient(minecraft ->
							minecraft.player.getInventory().countItem(
									net.minecraft.world.item.Items.COBBLESTONE) == 0),
					"the cobblestone should be gone from the inventory");
			ctx.takeScreenshot("05_after_throw");
			ctx.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
			ctx.waitTicks(5);

			// --- 4. Hotbar dragging (X only).
			ctx.runOnClient(minecraft -> FriendManager.first().setBehavior(new DragHotbarBehavior()));
			ctx.waitFor(minecraft ->
					Math.abs(HudOffsets.rendered(OffsetElement.HOTBAR).x) > 30, 20 * 30);
			assertThat(ctx.computeOnClient(minecraft ->
							HudOffsets.rendered(OffsetElement.HOTBAR).y == 0),
					"hotbar offset must stay on the bottom edge (y == 0)");
			ctx.takeScreenshot("06_hotbar_dragged");
			ctx.waitFor(minecraft -> allBarsHome(), 20 * 30);

			// --- 5. Peaceful mode: no pranks get scheduled.
			ctx.waitTicks(20 * 10);
			assertThat(ctx.computeOnClient(minecraft ->
							!ItemTheftController.isStealing() && allBarsHome()),
					"peaceful mode must not start pranks");
			ctx.takeScreenshot("07_peaceful");

			// --- 6. Facing: walk straight left, then straight right, and
			// screenshot mid-walk so the model's heading can be inspected.
			ctx.runOnClient(minecraft -> {
				Friend friend = FriendManager.first();
				float y = dev.screenfriend.core.ScreenGeom.height() / 2f;
				friend.pos.set(dev.screenfriend.core.ScreenGeom.width() - 60, y);
				friend.prevPos.set(friend.pos);
				friend.setBehavior(new WalkAcrossBehavior(new org.joml.Vector2f(40, y)));
			});
			ctx.waitTicks(30);
			ctx.takeScreenshot("08_walking_left");
			ctx.runOnClient(minecraft -> {
				Friend friend = FriendManager.first();
				float y = dev.screenfriend.core.ScreenGeom.height() / 2f;
				friend.pos.set(60, y);
				friend.prevPos.set(friend.pos);
				friend.setBehavior(new WalkAcrossBehavior(
						new org.joml.Vector2f(dev.screenfriend.core.ScreenGeom.width() - 40, y)));
			});
			ctx.waitTicks(30);
			ctx.takeScreenshot("09_walking_right");

			// --- 7. Customization panel opens, previews, and closes cleanly.
			ctx.runOnClient(minecraft -> minecraft.setScreen(
					new dev.screenfriend.screen.FriendCustomizeScreen(null)));
			ctx.waitTicks(15);
			ctx.takeScreenshot("10_customize_panel");
			ctx.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
			ctx.waitTicks(5);
			assertThat(ctx.computeOnClient(minecraft -> minecraft.screen == null),
					"the panel should close with Escape");

			// --- 8. Model tour: previously problematic mobs walk across the
			// screen — keyframed animations (ticked dummy), size-normalized
			// stride, wide bodies un-clipped, hop gait with particles.
			String[] tour = {"minecraft:sniffer", "minecraft:spider", "minecraft:slime",
					"minecraft:snow_golem", "minecraft:axolotl", "minecraft:rabbit",
					"minecraft:phantom", "minecraft:blaze", "minecraft:chicken",
					"minecraft:bee", "minecraft:dolphin", "minecraft:ender_dragon",
					"minecraft:creaking", "minecraft:turtle", "minecraft:glow_squid"};
			int shot = 11;
			for (String id : tour) {
				ctx.runOnClient(minecraft -> {
					ConfigIO.get().mobs.get(0).mobModel = id;
					dev.screenfriend.core.FriendManager.syncWithConfig();
					Friend friend = FriendManager.first();
					float y = dev.screenfriend.core.ScreenGeom.height() / 2f;
					friend.pos.set(70, y);
					friend.prevPos.set(friend.pos);
					friend.setBehavior(new WalkAcrossBehavior(new org.joml.Vector2f(
							dev.screenfriend.core.ScreenGeom.width() - 50, y)));
				});
				ctx.waitTicks(20);
				// Mid-walk regression check: the walk cycle must swing at
				// vanilla intensity, min(worldSpeed * 4, 1) — the old hand-fed
				// pipeline fought the entity tick's zero-delta update and used
				// a flat ×2.5, leaving cycles at a fraction of that. Hop-gait
				// mobs rest between leaps, so only steady walkers are checked;
				// the dragon is exempt because its aiStep never runs the
				// vanilla walk-animation path (its model doesn't use it), and
				// the turtle because its pace is deliberately capped (below).
				if (!id.equals("minecraft:ender_dragon") && !id.equals("minecraft:turtle")
						&& ctx.computeOnClient(minecraft -> FriendManager.first().puppet().gait()
								== dev.screenfriend.core.PuppetHolder.Gait.WALK)) {
					float[] swing = ctx.computeOnClient(minecraft -> {
						net.minecraft.world.entity.LivingEntity entity =
								FriendManager.first().puppet().get();
						float pixelsPerBlock = FriendManager.first().spec.scale / Math.max(0.1f,
								Math.max(entity.getBbHeight(), entity.getBbWidth() * 0.6f));
						float speed = FriendManager.first().velocity.length();
						// Mirrors PuppetHolder: size-normalized, floored
						// at one block of stride per 16 screen pixels.
						float worldSpeed = Math.max(speed / pixelsPerBlock, speed / 16.0f);
						return new float[]{entity.walkAnimation.speed(),
								Math.min(worldSpeed * 4.0f, 1.0f)};
					});
					assertThat(swing[0] >= swing[1] * 0.75f && swing[0] <= 1.1f,
							id + " must swing its walk cycle at vanilla intensity, got "
									+ swing[0] + " for expected " + swing[1]
									+ " (a value above 1 means an overdriven high-multiplier"
									+ " mob like the creaking)");
				}
				// Renderer animation gates the puppet must satisfy while moving.
				if (id.equals("minecraft:bee")) {
					assertThat(!ctx.computeOnClient(minecraft ->
									FriendManager.first().puppet().get().onGround()),
							"the bee must be airborne or its wings freeze");
				}
				if (id.equals("minecraft:dolphin")) {
					assertThat(ctx.computeOnClient(minecraft ->
									FriendManager.first().puppet().get().getDeltaMovement()
											.horizontalDistanceSqr() > 1.0E-7),
							"the dolphin must report horizontal motion or it stops swimming");
				}
				if (id.equals("minecraft:turtle")) {
					// The turtle's land pose swings flippers 8 radians × limb
					// swing; the puppet caps its pace to a crawl so they
					// paddle instead of spinning in circles.
					float swing = ctx.computeOnClient(minecraft ->
							FriendManager.first().puppet().get().walkAnimation.speed());
					assertThat(swing > 0.05f && swing <= 0.2f,
							"the turtle must crawl gently, got swing " + swing);
				}
				if (id.equals("minecraft:ender_dragon")) {
					float offBy = ctx.computeOnClient(minecraft -> net.minecraft.util.Mth.wrapDegrees(
							FriendManager.first().puppet().get().getYRot()
									- FriendManager.first().yaw));
					assertThat(Math.abs(offBy) < 0.5f,
							"the dragon's backwards model must get a 180° yaw flip, off by " + offBy);
				}
				ctx.waitTicks(15);
				ctx.takeScreenshot(String.format("%02d_tour_%s", shot++,
						id.substring(id.indexOf(':') + 1)));
			}
			assertThat(ctx.computeOnClient(minecraft -> FriendManager.isActive()),
					"the friend must survive the whole model tour");

			// --- 8b. The squid tentacle cycle must keep looping: the client
			// clamps it at 2π and waits for a server entity event the
			// serverless puppet has to send itself. The glow squid is still
			// selected from the tour; by now (35 + 60 ticks) at least one
			// full cycle (~31-63 ticks) has hit the clamp.
			ctx.waitTicks(60);
			assertThat(ctx.computeOnClient(minecraft -> {
				net.minecraft.world.entity.animal.squid.Squid squid =
						(net.minecraft.world.entity.animal.squid.Squid)
								FriendManager.first().puppet().get();
				return squid.tentacleMovement != squid.oldTentacleMovement;
			}), "squid tentacles must still be pulsing after their first 2π cycle");

			// --- 9. Timing diagnostics: the gametest harness fast-forwards
			// ticks (no wall-clock pacing), so animations LOOK sped up in the
			// test window. Log the actual rate, and prove the puppet is not
			// double-ticked (tickCount delta must equal the ticks waited).
			int ageBefore = ctx.computeOnClient(minecraft ->
					FriendManager.first().puppet().get().tickCount);
			long nanosBefore = System.nanoTime();
			ctx.waitTicks(100);
			long tookMillis = (System.nanoTime() - nanosBefore) / 1_000_000;
			int ageDelta = ctx.computeOnClient(minecraft ->
					FriendManager.first().puppet().get().tickCount) - ageBefore;
			dev.screenfriend.ScreenFriendClient.LOGGER.info(
					"[gametest timing] 100 waited ticks took {} ms wall time ({} effective TPS); puppet tickCount advanced by {}",
					tookMillis, Math.round(100_000.0 / Math.max(tookMillis, 1)), ageDelta);
			assertThat(ageDelta >= 99 && ageDelta <= 101,
					"puppet must tick exactly once per client tick, got " + ageDelta + "/100");

			// --- 10. Random-sit poses + cat textures. A red cat sits using
			// the real tamable sitting pose, driven by the same SitBehavior
			// the friend picks on its own. Long sit + long idle parks keep the
			// random behavior picker (which may legitimately choose ANOTHER
			// sit for cats) out of every assert.
			ctx.runOnClient(minecraft -> {
				ConfigIO.get().mobs.get(0).mobModel = "minecraft:cat";
				ConfigIO.get().mobs.get(0).variant = "minecraft:red";
				dev.screenfriend.core.FriendManager.syncWithConfig();
				Friend friend = FriendManager.first();
				friend.pos.set(dev.screenfriend.core.ScreenGeom.width() / 2f,
						dev.screenfriend.core.ScreenGeom.height() / 2f);
				friend.prevPos.set(friend.pos);
				friend.setBehavior(new SitBehavior(20 * 30));
			});
			ctx.waitTicks(20);
			assertThat(ctx.computeOnClient(minecraft ->
							FriendManager.first().puppet().canSit()
									&& ((net.minecraft.world.entity.TamableAnimal)
											FriendManager.first().puppet().get()).isInSittingPose()),
					"the cat must be in its real sitting pose while SitBehavior runs");
			assertThat(ctx.computeOnClient(minecraft ->
							((net.minecraft.world.entity.animal.feline.Cat)
									FriendManager.first().puppet().get())
									.getVariant().value().assetInfo().texturePath().toString().contains("red")),
					"the cat must wear the configured minecraft:red variant texture");
			ctx.takeScreenshot("26_cat_sitting_red");
			// Natural stand-up. The sitting state is derived once per tick from
			// "the current behavior is a sit" (see Friend.tick), so this has to
			// run through real ticks — driving a detached SitBehavior by hand
			// never reaches the code that owns the flag.
			ctx.runOnClient(minecraft -> {
				ConfigIO.get().sitChancePercent = 0; // don't re-sit immediately
				FriendManager.first().setBehavior(new SitBehavior(10));
			});
			ctx.waitTicks(3);
			assertThat(ctx.computeOnClient(minecraft ->
							((net.minecraft.world.entity.TamableAnimal)
									FriendManager.first().puppet().get()).isInSittingPose()),
					"the cat must hold its sitting pose while the sit runs");
			ctx.waitTicks(20);
			assertThat(ctx.computeOnClient(minecraft ->
							!((net.minecraft.world.entity.TamableAnimal)
									FriendManager.first().puppet().get()).isInSittingPose()),
					"a sit that runs its full duration must clear the sitting pose");
			// The other way out: replacing the behavior mid-sit.
			ctx.runOnClient(minecraft ->
					FriendManager.first().setBehavior(new SitBehavior(20 * 60)));
			ctx.waitTicks(3);
			assertThat(ctx.computeOnClient(minecraft ->
							((net.minecraft.world.entity.TamableAnimal)
									FriendManager.first().puppet().get()).isInSittingPose()),
					"the cat must be seated again before the cancel is meaningful");
			ctx.runOnClient(minecraft -> FriendManager.first().setBehavior(
					new dev.screenfriend.core.behavior.IdleBehavior(20 * 60)));
			ctx.waitTicks(3);
			assertThat(ctx.computeOnClient(minecraft ->
							!((net.minecraft.world.entity.TamableAnimal)
									FriendManager.first().puppet().get()).isInSittingPose()),
					"cancelling a sit must clear the sitting pose");

			// (Bipeds used to sit here too. They don't any more — the pose they
			// had to borrow displaced the model; see section 24.)

			// --- 11. Bat roost: fly to the top edge and latch upside down
			// (vanilla resting animation), then let go when cancelled.
			ctx.runOnClient(minecraft -> {
				ConfigIO.get().mobs.get(0).mobModel = "minecraft:bat";
				dev.screenfriend.core.FriendManager.syncWithConfig();
				Friend friend = FriendManager.first();
				friend.setBehavior(new BatHangBehavior(friend));
			});
			ctx.waitFor(minecraft ->
					FriendManager.first().puppet().isHanging(), 20 * 15);
			assertThat(ctx.computeOnClient(minecraft ->
							((net.minecraft.world.entity.ambient.Bat)
									FriendManager.first().puppet().get()).isResting()),
					"the latched bat must be in the vanilla resting (hanging) state");
			float batY = ctx.computeOnClient(minecraft -> FriendManager.first().pos.y);
			assertThat(batY <= ConfigIO.get().mobs.get(0).scale + 8,
					"the roosting bat must hang at the top edge of the window, got y=" + batY);
			ctx.waitTicks(10);
			ctx.takeScreenshot("28_bat_roosting");
			ctx.runOnClient(minecraft ->
					FriendManager.first().setBehavior(new dev.screenfriend.core.behavior.IdleBehavior(20 * 60)));
			assertThat(ctx.computeOnClient(minecraft ->
							!FriendManager.first().puppet().isHanging()),
					"cancelling the roost must release the bat");

			// --- 12. Hand-triggered events (the advanced settings buttons): a
			// ROOST request preempts the parked idle on the next tick, and a
			// fired trigger clears the pending slot. A SIT request on a bat is
			// impossible for the mob and must be dropped, not left pending.
			ctx.runOnClient(minecraft -> dev.screenfriend.core.EventTrigger.request(
					dev.screenfriend.core.EventTrigger.ROOST));
			ctx.waitFor(minecraft ->
					FriendManager.first().puppet().isHanging(), 20 * 15);
			assertThat(ctx.computeOnClient(minecraft ->
							dev.screenfriend.core.EventTrigger.pending() == null),
					"a fired trigger must clear the pending request");
			ctx.takeScreenshot("29_bat_roost_triggered");
			ctx.runOnClient(minecraft -> {
				FriendManager.first().setBehavior(new dev.screenfriend.core.behavior.IdleBehavior(20 * 60));
				dev.screenfriend.core.EventTrigger.request(dev.screenfriend.core.EventTrigger.SIT);
			});
			ctx.waitTicks(5);
			assertThat(ctx.computeOnClient(minecraft ->
							dev.screenfriend.core.EventTrigger.pending() == null
									&& !FriendManager.first().puppet().isSitting()),
					"a SIT request on a bat must be dropped immediately, not left pending");

			// The advanced settings screen must build with the new Events
			// category — every category's entries (including the custom
			// trigger buttons) are constructed eagerly in create().
			ctx.runOnClient(minecraft -> minecraft.setScreen(
					dev.screenfriend.config.ClothConfigScreenFactory.create(null)));
			ctx.waitTicks(10);
			ctx.takeScreenshot("30_advanced_settings");
			ctx.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
			ctx.waitTicks(5);
			assertThat(ctx.computeOnClient(minecraft -> minecraft.screen == null),
					"the advanced settings screen should close with Escape");

			// --- 13. Multi-mob scene: three different mobs live on screen at
			// once, each with its own model, texture and size. Surviving
			// friends keep their position when the scene is re-synced.
			ctx.runOnClient(minecraft -> {
				FriendConfig config = ConfigIO.get();
				config.mobs.clear();
				config.mobs.add(new dev.screenfriend.config.MobSpec("minecraft:allay", "minecraft:tabby", 28.0f));
				config.mobs.add(new dev.screenfriend.config.MobSpec("minecraft:cat", "minecraft:jellie", 34.0f));
				config.mobs.add(new dev.screenfriend.config.MobSpec("minecraft:zombie", "minecraft:tabby", 40.0f));
				FriendManager.syncWithConfig();
			});
			ctx.waitTicks(30); // everyone ticks, wanders, animates
			assertThat(ctx.computeOnClient(minecraft -> FriendManager.all().size() == 3),
					"the scene must have three living friends");
			assertThat(ctx.computeOnClient(minecraft -> {
				var second = FriendManager.all().get(1);
				return second.puppet().get() instanceof net.minecraft.world.entity.animal.feline.Cat cat
						&& cat.getVariant().value().assetInfo().texturePath().toString().contains("jellie")
						&& second.spec.scale == 34.0f;
			}), "the second friend must be a jellie cat at its own size");
			ctx.takeScreenshot("31_three_mob_scene");
			// Re-sync with an edited spec: the friend object (and position)
			// survives, only the model swaps.
			org.joml.Vector2f posBefore = ctx.computeOnClient(minecraft ->
					new org.joml.Vector2f(FriendManager.all().get(1).pos));
			ctx.runOnClient(minecraft -> {
				ConfigIO.get().mobs.get(1).mobModel = "minecraft:wolf";
				FriendManager.syncWithConfig();
			});
			ctx.waitTicks(2);
			assertThat(ctx.computeOnClient(minecraft ->
							FriendManager.all().get(1).puppet().get()
									instanceof net.minecraft.world.entity.animal.wolf.Wolf
									&& FriendManager.all().get(1).pos.distance(posBefore) < 20.0f),
					"swapping a spec must keep the friend near its position, new model in place");

			// --- 14. Presets: a named scene round-trips through the config
			// JSON on disk exactly (what save() wrote, a fresh load parses).
			ctx.runOnClient(minecraft -> {
				FriendConfig config = ConfigIO.get();
				java.util.List<dev.screenfriend.config.MobSpec> scene = new java.util.ArrayList<>();
				for (dev.screenfriend.config.MobSpec spec : config.mobs) {
					scene.add(spec.copy());
				}
				config.presets.put("test scene", scene);
				ConfigIO.save(config);
			});
			FriendConfig reloaded;
			try {
				java.nio.file.Path configPath = net.fabricmc.loader.api.FabricLoader.getInstance()
						.getConfigDir().resolve("screen_friend.json");
				reloaded = new com.google.gson.Gson().fromJson(
						java.nio.file.Files.readString(configPath), FriendConfig.class);
			} catch (java.io.IOException e) {
				throw new AssertionError("config file must be readable", e);
			}
			reloaded.sanitize();
			java.util.List<dev.screenfriend.config.MobSpec> preset = reloaded.presets.get("test scene");
			assertThat(preset != null && preset.size() == 3,
					"the saved preset must survive a JSON round-trip with all three mobs");
			assertThat(preset.get(1).mobModel.equals("minecraft:wolf")
							&& preset.get(1).scale == 34.0f,
					"the preset must keep each mob's model and size");
			// Loading a preset (what the panel's Load button does) rebuilds
			// the scene from the stored specs.
			ctx.runOnClient(minecraft -> {
				FriendConfig config = ConfigIO.get();
				config.mobs.clear();
				for (dev.screenfriend.config.MobSpec spec : config.presets.get("test scene")) {
					config.mobs.add(spec.copy());
				}
				FriendManager.syncWithConfig();
			});
			assertThat(ctx.computeOnClient(minecraft -> FriendManager.all().size() == 3),
					"loading the preset must restore the three-mob scene");

			// --- 14b. The panel's preset list scrolls: seed more presets than
			// fit at once and screenshot the panel so several rows show (the
			// old cycle button only ever exposed one).
			ctx.runOnClient(minecraft -> {
				FriendConfig config = ConfigIO.get();
				config.presets.clear();
				for (int i = 1; i <= 6; i++) {
					java.util.List<dev.screenfriend.config.MobSpec> scene = new java.util.ArrayList<>();
					scene.add(new dev.screenfriend.config.MobSpec());
					config.presets.put("preset " + i, scene);
				}
				ConfigIO.save(config);
				minecraft.setScreen(new dev.screenfriend.screen.FriendCustomizeScreen(null));
			});
			ctx.waitTicks(10);
			assertThat(ctx.computeOnClient(minecraft ->
							minecraft.screen instanceof dev.screenfriend.screen.FriendCustomizeScreen),
					"the customization panel should be open for the preset-list screenshot");
			ctx.takeScreenshot("32_preset_list");
			ctx.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
			ctx.waitTicks(5);

			// --- 15. Night lighting: friends stay full-bright at any time of
			// day. Under the open sky the puppet is lit only by sky
			// light, dimmed hard by the night curve, so at
			// midnight it would render dark.
			// FriendRenderer forces LightTexture.FULL_BRIGHT — whose block
			// component the day/night cycle never dims — exactly as the vanilla
			// inventory preview does. Freeze a plainly-lit cow centre-screen at
			// midnight and screenshot it to eyeball that it reads bright.
			ctx.runOnClient(minecraft -> {
				FriendConfig config = ConfigIO.get();
				config.presets.clear();
				config.mobs.clear();
				config.mobs.add(new dev.screenfriend.config.MobSpec("minecraft:cow", "minecraft:tabby", 48.0f));
				FriendManager.syncWithConfig();
				Friend friend = FriendManager.first();
				friend.pos.set(dev.screenfriend.core.ScreenGeom.width() / 2f,
						dev.screenfriend.core.ScreenGeom.height() / 2f);
				friend.prevPos.set(friend.pos);
				friend.setBehavior(new dev.screenfriend.core.behavior.IdleBehavior(20 * 60));
			});
			world.getServer().runCommand("gamerule doDaylightCycle false");
			world.getServer().runCommand("weather clear");
			world.getServer().runCommand("time set midnight");
			// Wait for the client's sky-darken to reach full night (~11) so the
			// screenshot is genuinely a dark time of day.
			ctx.waitFor(minecraft -> minecraft.level.getSkyDarken() >= 10, 20 * 20);
			ctx.waitTicks(10);
			assertThat(ctx.computeOnClient(minecraft -> minecraft.level.getSkyDarken() >= 10),
					"the world must be at full night for the lighting screenshot to be meaningful");
			// The cow now stands on the ground (the puppet follows the player),
			// so the render extractor bakes a drop shadow into its state.
			// markPuppet must strip it, or friends drag a shadow blob over the
			// HUD. Prove the scenario really produces a shadow, then that it's
			// cleared.
			boolean[] shadow = ctx.computeOnClient(minecraft -> {
				net.minecraft.world.entity.LivingEntity entity = FriendManager.first().puppet().get();
				var renderer = minecraft.getEntityRenderDispatcher().getRenderer(entity);
				var raw = renderer.createRenderState(entity, 1.0f);
				boolean had = !raw.shadowPieces.isEmpty();
				dev.screenfriend.compat.ScreenFriendRenderState.markPuppet(raw);
				return new boolean[]{had, raw.shadowPieces.isEmpty()};
			});
			assertThat(shadow[0],
					"the grounded puppet must actually get a shadow, else this check is vacuous");
			assertThat(shadow[1], "markPuppet must strip the puppet's ground shadow");
			ctx.takeScreenshot("33_friend_at_night");

			// --- 16. Scene-slot pagination: with more mobs than fit in the
			// scene bar, the numbered tabs page instead of overflowing. Seed a
			// big scene, open the panel, confirm a next-page ">" control exists
			// while a prev-page "<" does not (page 0), then click ">" and
			// confirm a "<" appears.
			ctx.runOnClient(minecraft -> {
				FriendConfig config = ConfigIO.get();
				config.presets.clear();
				config.mobs.clear();
				for (int i = 0; i < 50; i++) {
					config.mobs.add(new dev.screenfriend.config.MobSpec());
				}
				FriendManager.syncWithConfig();
				minecraft.setScreen(new dev.screenfriend.screen.FriendCustomizeScreen(null));
			});
			ctx.waitTicks(10);
			assertThat(ctx.computeOnClient(minecraft -> sceneBarButton(minecraft, ">") != null),
					"a scene too big for one row must show a next-page control");
			assertThat(ctx.computeOnClient(minecraft -> sceneBarButton(minecraft, "<") == null),
					"the first page must not show a prev-page control");
			ctx.takeScreenshot("34_scene_tabs_page1");
			ctx.runOnClient(minecraft -> {
				var next = sceneBarButton(minecraft, ">");
				if (next != null) {
					next.onPress(new net.minecraft.client.input.MouseButtonEvent(
							next.getX() + 2.0, next.getY() + 2.0,
							new net.minecraft.client.input.MouseButtonInfo(0, 0)));
				}
			});
			ctx.waitTicks(5);
			assertThat(ctx.computeOnClient(minecraft -> sceneBarButton(minecraft, "<") != null),
					"after paging right, a prev-page control must appear");
			ctx.takeScreenshot("35_scene_tabs_page2");
			ctx.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
			ctx.waitTicks(5);

			// --- 17. A puppet's ambient effects must stay out of the world.
			// The puppet ticks at the player's position (so EMF doesn't LOD its
			// animation), and a mob spills particles from its own tick — a
			// blaze smokes constantly — which would erupt inside the player.
			// PuppetTickGuard + ClientLevelMixin drop particles spawned during
			// the puppet's tick, while the world's own keep working.
			ctx.runOnClient(minecraft -> {
				FriendConfig config = ConfigIO.get();
				config.presets.clear();
				config.mobs.clear();
				config.mobs.add(new dev.screenfriend.config.MobSpec(
						"minecraft:blaze", "minecraft:tabby", 40.0f));
				FriendManager.syncWithConfig();
				minecraft.particleEngine.clearParticles();
			});
			ctx.waitTicks(60); // dozens of blaze ticks, every one of them smoking
			int leaked = ctx.computeOnClient(minecraft ->
					Integer.parseInt(minecraft.particleEngine.countParticles()));
			assertThat(leaked == 0,
					"a blaze puppet must not spill particles into the world, got " + leaked);
			// Control: an unguarded particle still reaches the world, so the
			// check above cannot pass merely because nothing spawns here.
			ctx.runOnClient(minecraft -> minecraft.level.addParticle(
					net.minecraft.core.particles.ParticleTypes.FLAME,
					minecraft.player.getX(), minecraft.player.getY() + 1.0,
					minecraft.player.getZ(), 0.0, 0.0, 0.0));
			ctx.waitTicks(2);
			assertThat(ctx.computeOnClient(minecraft ->
							Integer.parseInt(minecraft.particleEngine.countParticles()) > 0),
					"an unguarded particle must still reach the world");

			// --- 18. Mob variants are no longer cat-only. Any mob with a
			// data-driven variant registry (chicken, cow, pig, frog, wolf) can be
			// dressed from the panel — that is the "group" a resource pack hangs
			// its variant textures off, e.g. the cold vs temperate chicken.
			ctx.runOnClient(minecraft -> {
				FriendConfig config = ConfigIO.get();
				config.mobs.clear();
				config.mobs.add(new dev.screenfriend.config.MobSpec(
						"minecraft:chicken", "minecraft:cold", 48.0f));
				FriendManager.syncWithConfig();
			});
			ctx.waitTicks(10);
			java.util.List<String> chickenVariants = ctx.computeOnClient(minecraft ->
					dev.screenfriend.core.MobVariants.idsFor(FriendManager.first().puppet().get()));
			assertThat(chickenVariants.contains("minecraft:cold")
							&& chickenVariants.contains("minecraft:temperate"),
					"the chicken must offer its registry variants, got " + chickenVariants);
			assertThat(ctx.computeOnClient(minecraft ->
							FriendManager.first().puppet().get()
									instanceof net.minecraft.world.entity.animal.chicken.Chicken chicken
									&& chicken.getVariant().unwrapKey()
											.map(key -> key.identifier().toString()).orElse("")
											.equals("minecraft:cold")),
					"the chicken must wear the configured minecraft:cold variant");
			ctx.takeScreenshot("36_chicken_cold_variant");
			// The panel must actually offer the control: with a chicken selected
			// the variant button is visible (it stays hidden for mobs that have
			// no variant to pick, which is most of them).
			ctx.runOnClient(minecraft -> minecraft.setScreen(
					new dev.screenfriend.screen.FriendCustomizeScreen(null)));
			ctx.waitTicks(10);
			assertThat(ctx.computeOnClient(minecraft -> {
				for (net.minecraft.client.gui.components.events.GuiEventListener child
						: ((net.minecraft.client.gui.screens.Screen) minecraft.screen).children()) {
					if (child instanceof net.minecraft.client.gui.components.Button button
							&& button.visible
							&& button.getMessage().getString().startsWith("Variant")) {
						return true;
					}
				}
				return false;
			}), "the panel must show a visible Variant button for a chicken");
			ctx.takeScreenshot("37_chicken_variant_button");
			ctx.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
			ctx.waitTicks(5);
			// A variant id belonging to another mob must be ignored, not crash.
			ctx.runOnClient(minecraft -> {
				ConfigIO.get().mobs.get(0).variant = "minecraft:jellie"; // a cat's
				FriendManager.syncWithConfig();
			});
			ctx.waitTicks(5);
			assertThat(ctx.computeOnClient(minecraft ->
							FriendManager.first().puppet().get()
									instanceof net.minecraft.world.entity.animal.chicken.Chicken),
					"a foreign variant id must leave the chicken intact");

			// Enum-backed variants count too (parrot colours, fox, rabbit,
			// axolotl, mooshroom, llama) — they have no registry to enumerate,
			// so the enum constants are the list.
			ctx.runOnClient(minecraft -> {
				FriendConfig config = ConfigIO.get();
				config.mobs.clear();
				config.mobs.add(new dev.screenfriend.config.MobSpec(
						"minecraft:parrot", "green", 48.0f));
				FriendManager.syncWithConfig();
			});
			ctx.waitTicks(10);
			java.util.List<String> parrotVariants = ctx.computeOnClient(minecraft ->
					dev.screenfriend.core.MobVariants.idsFor(FriendManager.first().puppet().get()));
			assertThat(parrotVariants.contains("green") && parrotVariants.size() >= 5,
					"the parrot must offer its enum variants, got " + parrotVariants);
			assertThat(ctx.computeOnClient(minecraft ->
							FriendManager.first().puppet().get()
									instanceof net.minecraft.world.entity.animal.parrot.Parrot parrot
									&& parrot.getVariant() == net.minecraft.world.entity.animal.parrot.Parrot.Variant.GREEN),
					"the parrot must wear the configured green variant");
			ctx.takeScreenshot("39_parrot_green_variant");

			// --- 20. Pack variants are discovered, not guessed. A pack declares
			// its named variants in its own .properties (name.N=Whisperer), which
			// is an ordinary resource we can read — so the cycler can offer real
			// names in a stable order instead of re-rolling a hash. The fixture
			// at assets/minecraft/optifine/cem/pig.properties stands in for a
			// pack; it lives in the gametest source set only.
			ctx.runOnClient(minecraft -> {
				FriendConfig config = ConfigIO.get();
				config.mobs.clear();
				config.mobs.add(new dev.screenfriend.config.MobSpec("minecraft:pig", "", 48.0f));
				FriendManager.syncWithConfig();
			});
			ctx.waitTicks(10);
			java.util.List<dev.screenfriend.core.PackVariants.Variant> packVariants =
					ctx.computeOnClient(minecraft -> dev.screenfriend.core.PackVariants.discover(
							FriendManager.first().puppet().get()));
			java.util.List<String> packLabels = packVariants.stream()
					.map(dev.screenfriend.core.PackVariants.Variant::label).toList();
			assertThat(packLabels.contains("Wanderer"),
					"a pack's name.N variant must be discovered, got " + packLabels);
			assertThat(packLabels.contains("Shadowhog") && packLabels.contains("Bristleback"),
					"a rule listing several names must yield one entry each, got " + packLabels);
			assertThat(packLabels.stream().noneMatch(label -> label.startsWith("regex:")),
					"a regex name matcher is not a literal name and must be skipped, got " + packLabels);
			// Selecting a named variant is just naming the puppet, and the seed
			// each skin is found under must reproduce that skin exactly.
			assertThat(dev.screenfriend.core.MobPuppet.uuidForSeed(7)
							.equals(dev.screenfriend.core.MobPuppet.uuidForSeed(7))
							&& !dev.screenfriend.core.MobPuppet.uuidForSeed(7)
									.equals(dev.screenfriend.core.MobPuppet.uuidForSeed(8)),
					"a variant seed must map to one stable, distinct identity");

			// Villagers (and the zombie kind) wear a biome type, which is a
			// registry like any other once it's reached through the right key.
			ctx.runOnClient(minecraft -> {
				FriendConfig config = ConfigIO.get();
				config.mobs.clear();
				config.mobs.add(new dev.screenfriend.config.MobSpec(
						"minecraft:villager", "minecraft:snow", 48.0f));
				FriendManager.syncWithConfig();
			});
			ctx.waitTicks(10);
			java.util.List<String> villagerVariants = ctx.computeOnClient(minecraft ->
					dev.screenfriend.core.MobVariants.idsFor(FriendManager.first().puppet().get()));
			assertThat(villagerVariants.contains("minecraft:snow")
							&& villagerVariants.contains("minecraft:desert"),
					"the villager must offer its biome types, got " + villagerVariants);
			ctx.takeScreenshot("40_villager_snow_variant");

			// Profession is a second, independent axis: the biome type colours
			// the outfit, the trade dresses it.
			ctx.runOnClient(minecraft -> {
				ConfigIO.get().mobs.get(0).profession = "minecraft:librarian";
				FriendManager.syncWithConfig();
			});
			ctx.waitTicks(10);
			java.util.List<String> professions = ctx.computeOnClient(minecraft ->
					dev.screenfriend.core.MobVariants.professionIdsFor(
							FriendManager.first().puppet().get()));
			assertThat(professions.contains("minecraft:librarian")
							&& professions.contains("minecraft:farmer"),
					"the villager must offer its professions, got " + professions);
			assertThat(ctx.computeOnClient(minecraft ->
							FriendManager.first().puppet().get()
									instanceof net.minecraft.world.entity.npc.villager.Villager villager
									&& villager.getVillagerData().profession().getRegisteredName()
											.equals("minecraft:librarian")
									// A profession only dresses the villager from level 1.
									&& villager.getVillagerData().level() >= 1),
					"the villager must take the configured trade, at a level that shows it");
			// The biome type must survive being given a trade — they are separate axes.
			assertThat(ctx.computeOnClient(minecraft ->
							FriendManager.first().puppet().get()
									instanceof net.minecraft.world.entity.npc.villager.Villager villager
									&& villager.getVillagerData().type().getRegisteredName()
											.equals("minecraft:snow")),
					"setting a profession must not disturb the villager's biome type");
			ctx.takeScreenshot("41_villager_librarian");

			// The panel must actually offer the trade cycler. Choosing a mob from
			// the list doesn't rebuild the screen, so a button that is only built
			// when the mob happens to be right at init() would never show up —
			// which is exactly what hid this one.
			ctx.runOnClient(minecraft -> minecraft.setScreen(
					new dev.screenfriend.screen.FriendCustomizeScreen(null)));
			ctx.waitTicks(10);
			assertThat(ctx.computeOnClient(minecraft -> {
				int shown = 0;
				for (net.minecraft.client.gui.components.events.GuiEventListener child
						: ((net.minecraft.client.gui.screens.Screen) minecraft.screen).children()) {
					if (child instanceof net.minecraft.client.gui.components.Button button
							&& button.visible
							&& ("Librarian".equals(button.getMessage().getString())
									|| button.getMessage().getString().startsWith("Variant"))) {
						shown++;
					}
				}
				// Both axes at once: the biome type and the trade.
				return shown == 2;
			}), "a villager must show both the variant and the profession cycler");
			ctx.takeScreenshot("42_villager_both_cyclers");
			ctx.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
			ctx.waitTicks(5);

			// --- 21. A puppet must stay silent. It ticks at the player's
			// position, and a mob's tick is where it makes noise — the phantom's
			// swoop was audible from the HUD. setSilent covers only
			// Entity.playSound, so PuppetTickGuard + SoundManagerMixin refuse at
			// the one point every path reaches.
			assertThat(ctx.computeOnClient(minecraft -> {
				dev.screenfriend.compat.PuppetTickGuard.begin();
				try {
					return minecraft.getSoundManager().play(
							net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
									net.minecraft.sounds.SoundEvents.PHANTOM_FLAP, 1.0f))
							== net.minecraft.client.sounds.SoundEngine.PlayResult.NOT_STARTED;
				} finally {
					dev.screenfriend.compat.PuppetTickGuard.end();
				}
			}), "a sound raised during the puppet's tick must be refused");
			assertThat(ctx.computeOnClient(minecraft ->
							minecraft.getSoundManager().play(
									net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
											net.minecraft.sounds.SoundEvents.PHANTOM_FLAP, 1.0f))
									!= net.minecraft.client.sounds.SoundEngine.PlayResult.NOT_STARTED),
					"the same sound outside the puppet's tick must still play");

			// --- 19. Resource-pack variants, generically. Packs choose a model
			// or texture with OptiFine rules over the entity itself — AL's
			// Enderman keys 10 of its 13 models on name.N=Whisperer/Slenderman/…,
			// the FA chicken rolls weights.N against the entity's identity — and
			// no API lists them for an arbitrary pack. So the panel feeds the
			// puppet those two inputs instead, which works for any mob and any
			// such pack with no per-mob code.
			ctx.runOnClient(minecraft -> {
				FriendConfig config = ConfigIO.get();
				config.mobs.clear();
				dev.screenfriend.config.MobSpec spec =
						new dev.screenfriend.config.MobSpec("minecraft:enderman", "", 48.0f);
				spec.customName = "Slenderman";
				spec.variantSeed = 5;
				config.mobs.add(spec);
				FriendManager.syncWithConfig();
			});
			ctx.waitTicks(10);
			assertThat(ctx.computeOnClient(minecraft -> {
				net.minecraft.world.entity.LivingEntity entity =
						FriendManager.first().puppet().get();
				return entity.hasCustomName()
						&& "Slenderman".equals(entity.getCustomName().getString());
			}), "the puppet must carry the configured name so name.N pack rules match");
			java.util.UUID seeded = java.util.UUID.nameUUIDFromBytes(
					"screen_friend:variant:5".getBytes(java.nio.charset.StandardCharsets.UTF_8));
			assertThat(ctx.computeOnClient(minecraft ->
							FriendManager.first().puppet().get().getUUID().equals(seeded)),
					"the seed must fold into the puppet's identity so weights.N rolls follow it");
			// Naming the puppet must not float a label over the HUD.
			assertThat(ctx.computeOnClient(minecraft -> {
				net.minecraft.world.entity.LivingEntity entity =
						FriendManager.first().puppet().get();
				var renderer = minecraft.getEntityRenderDispatcher().getRenderer(entity);
				var state = renderer.createRenderState(entity, 1.0f);
				dev.screenfriend.compat.ScreenFriendRenderState.markPuppet(state);
				return state.nameTag == null;
			}), "a named puppet must not render a name tag on the HUD");
			ctx.takeScreenshot("38_named_variant_puppet");
			// The pick has to survive a restart, so round-trip it through disk.
			ctx.runOnClient(minecraft -> ConfigIO.save(ConfigIO.get()));
			FriendConfig persisted;
			try {
				java.nio.file.Path configPath = net.fabricmc.loader.api.FabricLoader.getInstance()
						.getConfigDir().resolve("screen_friend.json");
				persisted = new com.google.gson.Gson().fromJson(
						java.nio.file.Files.readString(configPath), FriendConfig.class);
			} catch (java.io.IOException e) {
				throw new AssertionError("config file must be readable", e);
			}
			persisted.sanitize();
			assertThat("Slenderman".equals(persisted.mobs.get(0).customName)
							&& persisted.mobs.get(0).variantSeed == 5,
					"the chosen pack variant must survive a config round-trip");

			// --- 22. The panel's scrollbars must be grabbable with the mouse.
			// Vanilla parks a list's scrollbar past its rows, which for a list only
			// as wide as its rows falls outside the widget itself — and a screen
			// hands a click to the first child the pointer is *over*, so a bar out
			// there draws but never receives one. Only the wheel worked.
			ctx.runOnClient(minecraft -> {
				FriendConfig config = ConfigIO.get();
				config.mobs.clear();
				config.mobs.add(new dev.screenfriend.config.MobSpec());
				FriendManager.syncWithConfig();
				minecraft.setScreen(new dev.screenfriend.screen.FriendCustomizeScreen(null));
			});
			ctx.waitTicks(10);
			// The mob list carries every living entity type, so it always
			// overflows — without that the drag below would have nowhere to go and
			// the whole section would pass on an unscrollable list.
			assertThat(ctx.computeOnClient(minecraft -> scrollableList(minecraft) != null),
					"the panel must have a list with something to scroll");

			double dragged = ctx.computeOnClient(minecraft -> {
				var list = scrollableList(minecraft);
				var screen = (net.minecraft.client.gui.screens.Screen) minecraft.screen;
				list.setScrollAmount(0.0);
				// Just inside the list's right edge, where the bar now lives.
				double x = list.getX() + list.getWidth() - 3.0;
				double y = list.getY() + 4.0;
				screen.mouseClicked(mouseAt(x, y), false);
				screen.mouseDragged(mouseAt(x, y + 40.0), 0.0, 40.0);
				double scrolled = list.scrollAmount();
				screen.mouseReleased(mouseAt(x, y + 40.0));
				return scrolled;
			});
			assertThat(dragged > 0.0,
					"dragging the scrollbar must scroll the list, moved " + dragged);
			ctx.takeScreenshot("43_scrollbar_dragged");

			// Control: the column the bar used to occupy — three pixels past the
			// widget — must still do nothing, so the check above is about the bar
			// being reachable and not about any drag anywhere scrolling.
			double outside = ctx.computeOnClient(minecraft -> {
				var list = scrollableList(minecraft);
				var screen = (net.minecraft.client.gui.screens.Screen) minecraft.screen;
				list.setScrollAmount(0.0);
				double x = list.getX() + list.getWidth() + 3.0;
				double y = list.getY() + 4.0;
				screen.mouseClicked(mouseAt(x, y), false);
				screen.mouseDragged(mouseAt(x, y + 40.0), 0.0, 40.0);
				double scrolled = list.scrollAmount();
				screen.mouseReleased(mouseAt(x, y + 40.0));
				return scrolled;
			});
			assertThat(outside == 0.0,
					"dragging outside the list must not scroll it, moved " + outside);

			// --- 23. Search results must land in view. Rows are laid out against
			// the scroll offset in force when they are added, and nothing
			// re-clamps it when the list gets shorter — so typing a filter while
			// scrolled down parked the handful of matches above the viewport and
			// showed blank space until you scrolled back up.
			ctx.runOnClient(minecraft -> {
				var list = scrollableList(minecraft);
				list.setScrollAmount(list.maxScrollAmount()); // as if browsing the tail
				searchBox(minecraft).setValue("warden");
			});
			ctx.waitTicks(5);
			assertThat(ctx.computeOnClient(minecraft -> {
				var list = scrollableList(minecraft);
				// A filter this narrow leaves the list unscrollable, so it drops
				// out of scrollableList() — that alone is the shape we want.
				return list == null;
			}), "a one-mob search result must not leave the list scrollable");
			// The rows have to be where the eye is: first match inside the box.
			assertThat(ctx.computeOnClient(minecraft -> {
				var list = mobList(minecraft);
				return list.children().size() == 1
						&& list.getRowTop(0) >= list.getY()
						&& list.getRowTop(0) < list.getY() + list.getHeight();
			}), "the search result must be visible without scrolling back up");
			ctx.takeScreenshot("44_search_result_in_view");
			// Control: clearing the filter refills the long list, which must be
			// scrollable again — otherwise the check above would be satisfied by
			// a list that simply never has content.
			ctx.runOnClient(minecraft -> searchBox(minecraft).setValue(""));
			ctx.waitTicks(5);
			assertThat(ctx.computeOnClient(minecraft -> {
				var list = mobList(minecraft);
				return list.children().size() > 1 && list.maxScrollAmount() > 0
						&& list.scrollAmount() == 0.0;
			}), "clearing the search must restore the full list, shown from the top");

			ctx.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
			ctx.waitTicks(5);

			// --- 24. Sitting down must be a movement, not a jump.
			// A biped has no sitting animation, so its legs are folded into the
			// vanilla riding angle and the model is lowered onto the ground line to
			// meet them. Done independently those read as a teleport: the legs shut
			// in one frame while the body slid down after them, leaving the mob
			// hanging fully seated in mid-air. Both now run off one blend.
			ctx.runOnClient(minecraft -> {
				FriendConfig config = ConfigIO.get();
				config.aggressiveness = FriendConfig.Aggressiveness.PEACEFUL;
				config.mobs.clear();
				config.mobs.add(new dev.screenfriend.config.MobSpec(
						"minecraft:enderman", "", 48.0f));
				FriendManager.syncWithConfig();
			});
			ctx.waitTicks(10);
			assertThat(ctx.computeOnClient(minecraft ->
							FriendManager.first().puppet().canSit()),
					"a biped must be able to sit");
			ctx.runOnClient(minecraft -> {
				Friend friend = FriendManager.first();
				friend.pos.set(dev.screenfriend.core.ScreenGeom.width() / 2f,
						dev.screenfriend.core.ScreenGeom.height() / 2f);
				friend.prevPos.set(friend.pos);
				friend.stop();
				friend.setBehavior(new SitBehavior(20 * 60));
			});
			// Watch the whole fold, tick by tick.
			float biggestStep = 0.0f;
			int partway = 0;
			float previous = 0.0f;
			for (int tick = 0; tick < 20; tick++) {
				ctx.waitTicks(1);
				float now = ctx.computeOnClient(minecraft ->
						FriendManager.first().sitOffset(1.0f));
				biggestStep = Math.max(biggestStep, Math.abs(now - previous));
				previous = now;
				if (ctx.computeOnClient(minecraft -> {
					float blend = FriendManager.first().sitBlend(1.0f);
					return blend > 0.05f && blend < 0.95f;
				})) {
					partway++;
				}
			}
			float seated = previous;
			assertThat(seated > 0.0f,
					"a seated biped must end up lowered onto its ground line");
			// The blend is what the leg fold reads, so intermediate values are the
			// evidence that the pose is folding WITH the drop rather than snapping
			// shut on the first frame the way the passenger flag did.
			assertThat(partway >= 3,
					"the seat must be entered part-folded, saw " + partway + " such ticks");
			assertThat(biggestStep <= seated / 4.0f,
					"the drop must be spread out, but one tick moved " + biggestStep
							+ " of " + seated);
			// The legs must ACTUALLY be folded, which nothing above can see:
			// every assertion so far reads this mod's own state and would pass
			// just as happily if the pose never reached the model. Models are
			// shared singletons and keep the rotations last applied to them, so
			// read the enderman's own leg straight off it after a frame.
			// The enderman is the mob to test it on: its model clamps leg pitch
			// to +-0.4 rad just after HumanoidModel poses it, so a fold applied
			// any earlier gets cut down and this reads about -0.4.
			float seatedLeg = ctx.computeOnClient(ScreenFriendGameTest::rightLegPitch);
			assertThat(seatedLeg < -0.9f,
					"a seated biped's legs must be folded past its model's own clamp, got "
							+ seatedLeg);
			ctx.takeScreenshot("45_enderman_seated");

			// Control: standing, the same leg sits back inside that clamp — so
			// the check above is about the fold, not about a constant.
			ctx.runOnClient(minecraft -> FriendManager.first().setBehavior(
					new dev.screenfriend.core.behavior.IdleBehavior(20 * 60)));
			ctx.waitTicks(25);
			float standingLeg = ctx.computeOnClient(ScreenFriendGameTest::rightLegPitch);
			assertThat(Math.abs(standingLeg) < 0.45f,
					"a standing biped's legs must be unfolded again, got " + standingLeg);
			ctx.takeScreenshot("46_enderman_stood_up");

			// A tamable folds itself in place, so its sit must still not move it at
			// all — the drop belongs to the borrowed biped pose alone. Without this
			// the drop quietly applies to every sitter, cats included.
			ctx.runOnClient(minecraft -> {
				FriendConfig config = ConfigIO.get();
				config.mobs.clear();
				config.mobs.add(new dev.screenfriend.config.MobSpec(
						"minecraft:cat", "minecraft:tabby", 48.0f));
				FriendManager.syncWithConfig();
				Friend friend = FriendManager.first();
				friend.pos.set(dev.screenfriend.core.ScreenGeom.width() / 2f,
						dev.screenfriend.core.ScreenGeom.height() / 2f);
				friend.prevPos.set(friend.pos);
				friend.stop();
				friend.setBehavior(new SitBehavior(20 * 60));
			});
			ctx.waitTicks(20);
			assertThat(ctx.computeOnClient(minecraft ->
							FriendManager.first().puppet().isSitting()),
					"the cat must actually be sitting for this to measure anything");
			float catY = ctx.computeOnClient(minecraft ->
					FriendManager.first().renderY(1.0f));
			ctx.runOnClient(minecraft -> FriendManager.first().setBehavior(
					new dev.screenfriend.core.behavior.IdleBehavior(20 * 60)));
			float catDrift = 0.0f;
			for (int tick = 0; tick < 25; tick++) {
				ctx.waitTicks(1);
				catDrift = Math.max(catDrift, ctx.computeOnClient(minecraft ->
						Math.abs(FriendManager.first().renderY(1.0f) - catY)));
			}
			assertThat(ctx.computeOnClient(minecraft ->
							!FriendManager.first().puppet().isSitting()),
					"the cat must actually have stood back up");
			assertThat(catDrift < 1.0f,
					"a tamable's sit must not move it vertically, drifted " + catDrift);
			ctx.takeScreenshot("47_cat_sits_in_place");

			// --- 25. One sit running into the next must not flicker. The behavior
			// used to clear the sitting flag itself when it ran out, and the
			// replacement sit only asserts it on its FIRST tick — leaving a single
			// tick of standing in between. A pack-supplied model restarts its whole
			// riding animation on that flicker, which read as the friend jumping up
			// and sitting back down in a fraction of a second.
			ctx.runOnClient(minecraft -> {
				FriendConfig config = ConfigIO.get();
				config.aggressiveness = FriendConfig.Aggressiveness.PEACEFUL;
				config.sitChancePercent = 100; // the next pick is always another sit
				config.roostChancePercent = 0;
				config.mobs.clear();
				config.mobs.add(new dev.screenfriend.config.MobSpec(
						"minecraft:zombie", "", 48.0f));
				FriendManager.syncWithConfig();
				Friend friend = FriendManager.first();
				friend.stop();
				friend.setBehavior(new SitBehavior(30)); // runs out inside the window
			});
			// Fully seated first: the fold takes ten ticks, and measuring during
			// it would report the way in as a dip.
			ctx.waitTicks(15);
			assertThat(ctx.computeOnClient(minecraft ->
							FriendManager.first().sitBlend(1.0f) > 0.99f),
					"the friend must be all the way down before the seam is watched");
			int standingTicks = 0;
			float lowestBlend = 1.0f;
			for (int tick = 0; tick < 30; tick++) {
				ctx.waitTicks(1);
				if (!ctx.computeOnClient(minecraft ->
						FriendManager.first().puppet().isSitting())) {
					standingTicks++;
				}
				lowestBlend = Math.min(lowestBlend, ctx.computeOnClient(minecraft ->
						FriendManager.first().sitBlend(1.0f)));
			}
			assertThat(standingTicks == 0,
					"a sit followed by another sit must never let go, stood for "
							+ standingTicks + " ticks");
			assertThat(lowestBlend > 0.99f,
					"the seated pose must not dip between two sits, fell to " + lowestBlend);

			// Control: with the habit switched off, the same short sit DOES end and
			// the friend stands — so the check above is about the seam between two
			// sits, not about a friend that can never leave the seat.
			ctx.runOnClient(minecraft -> {
				ConfigIO.get().sitChancePercent = 0;
				Friend friend = FriendManager.first();
				friend.stop();
				friend.setBehavior(new SitBehavior(10));
			});
			ctx.waitTicks(40);
			assertThat(ctx.computeOnClient(minecraft ->
							!FriendManager.first().puppet().isSitting()
									&& FriendManager.first().sitBlend(1.0f) == 0.0f),
					"a sit that is not followed by another must actually end");

			// --- 26. [EMF] + FreshAnimations: a pack-modelled biped must sit as a
			// real passenger, and the pack's own riding animation must reach the
			// screen. Runs only where EMF/ETF are on the classpath (build.gradle
			// pulls them from the local manual-test instance when present) AND the
			// user's FreshAnimations zip exists — anywhere else it self-skips, so
			// CI and other machines see the test unchanged.
			// The manual-test instance's pack stack, in its priority order (later
			// in the list = higher priority: AL's on top). The instance location
			// comes from build.gradle's `screenfriend.instanceDir` property (set
			// in ~/.gradle/gradle.properties, outside the repo), handed in here
			// as a system property — no machine-specific path in the sources.
			String packsDir = System.getProperty("screenfriend.instancePacks");
			java.nio.file.Path packDir = packsDir == null
					? null : java.nio.file.Path.of(packsDir);
			String[] userPacks = {
					"FreshAnimations_v1.10.4.zip",
					"FA+All_Extensions-v1.8.1.zip",
					"AL's Enderman Revamped+FA 2.0.zip"};
			boolean emfHere = ctx.computeOnClient(minecraft ->
					dev.screenfriend.compat.EmfCompat.isAvailable());
			if (emfHere && packDir != null
					&& java.nio.file.Files.exists(packDir.resolve(userPacks[0]))) {
				dev.screenfriend.ScreenFriendClient.LOGGER.info(
						"[gametest] EMF present and FreshAnimations found - running the pack-sit section");
				ctx.runOnClient(minecraft -> {
					try {
						java.nio.file.Path packs = minecraft.gameDirectory.toPath().resolve("resourcepacks");
						java.nio.file.Files.createDirectories(packs);
						for (String pack : userPacks) {
							java.nio.file.Path source = packDir.resolve(pack);
							if (java.nio.file.Files.exists(source)) {
								java.nio.file.Files.copy(source, packs.resolve(pack),
										java.nio.file.StandardCopyOption.REPLACE_EXISTING);
							}
						}
					} catch (java.io.IOException e) {
						throw new AssertionError("could not stage the FreshAnimations packs", e);
					}
				});
				ctx.runOnClient(minecraft -> {
					var repo = minecraft.getResourcePackRepository();
					repo.reload();
					java.util.List<String> ids = new java.util.ArrayList<>(repo.getSelectedIds());
					for (String pack : userPacks) {
						String id = "file/" + pack;
						if (repo.isAvailable(id) && !ids.contains(id)) {
							ids.add(id);
						}
					}
					repo.setSelected(ids);
					minecraft.options.updateResourcePacks(repo);
				});
				// The reload runs behind the loading overlay; wait it out.
				ctx.waitTicks(5);
				ctx.waitFor(minecraft -> minecraft.getOverlay() == null, 20 * 120);
				ctx.waitTicks(10);

				// Sit three bipeds under the pack stack. FreshAnimations animates
				// riding for the piglin and (via its referenced _animations.jpm)
				// the zombie — so those two must sit as real passengers. The
				// enderman's animations never read is_riding, in the base pack or
				// in AL's Enderman Revamped, so the pack cannot show its seat:
				// the honest behavior is to not sit at all, rather than stand
				// while the drop slides the friend down the screen — which is
				// exactly the bug this section guards against.
				String[][] sitters = {
						{"minecraft:piglin", "51", "seats"},
						{"minecraft:zombie", "53", "seats"},
						{"minecraft:enderman", "55", "cannot"}};
				for (String[] sitter : sitters) {
					String id = sitter[0];
					int shotBase = Integer.parseInt(sitter[1]);
					boolean packSeats = "seats".equals(sitter[2]);
					// A fresh puppet AFTER the reload, so its model probe sees
					// the pack-replaced renderer.
					ctx.runOnClient(minecraft -> {
						FriendConfig config = ConfigIO.get();
						config.aggressiveness = FriendConfig.Aggressiveness.PEACEFUL;
						config.sitChancePercent = 0;
						config.roostChancePercent = 0;
						config.mobs.clear();
						config.mobs.add(new dev.screenfriend.config.MobSpec(id, "", 48.0f));
						FriendManager.syncWithConfig();
						Friend friend = FriendManager.first();
						friend.pos.set(dev.screenfriend.core.ScreenGeom.width() / 2f,
								dev.screenfriend.core.ScreenGeom.height() / 2f);
						friend.prevPos.set(friend.pos);
						friend.stop();
					});
					ctx.waitTicks(10);
					assertThat(ctx.computeOnClient(minecraft ->
									FriendManager.first().puppet().usesPackModel()),
							id + " must probe as pack-modelled under FreshAnimations");
					assertThat(ctx.computeOnClient(minecraft ->
									FriendManager.first().puppet().canSit()) == packSeats,
							id + (packSeats
									? " must be able to sit: its pack animates is_riding"
									: " must refuse to sit: no pack animation reads is_riding"));
					ctx.takeScreenshot(shotBase + "_" + id.substring(id.indexOf(':') + 1)
							+ "_standing");
					// Drive a sit either way: for a mob whose pack can't show it,
					// the flag must hold "standing" and the drop must never apply.
					ctx.runOnClient(minecraft ->
							FriendManager.first().setBehavior(new SitBehavior(20 * 60)));
					ctx.waitTicks(20);
					if (packSeats) {
						assertThat(ctx.computeOnClient(minecraft ->
										FriendManager.first().puppet().get().isPassenger()),
								id + " must sit as a real passenger (EMF is_riding)");
						assertThat(ctx.computeOnClient(minecraft ->
										FriendManager.first().sitOffset(1.0f)) > 0.0f,
								id + " must be lowered onto its ground line while seated");
					} else {
						assertThat(ctx.computeOnClient(minecraft ->
										!FriendManager.first().puppet().isSitting()
												&& !FriendManager.first().puppet().get().isPassenger()
												&& FriendManager.first().sitOffset(1.0f) == 0.0f),
								id + " must neither mount nor drop when its pack can't show a seat");
					}
					ctx.takeScreenshot((shotBase + 1) + "_" + id.substring(id.indexOf(':') + 1)
							+ "_sitting");
					ctx.runOnClient(minecraft -> FriendManager.first().setBehavior(
							new dev.screenfriend.core.behavior.IdleBehavior(20 * 60)));
					ctx.waitTicks(20);
					assertThat(ctx.computeOnClient(minecraft ->
									!FriendManager.first().puppet().get().isPassenger()),
							id + " must not stay mounted after the sit ends");
				}
			} else {
				dev.screenfriend.ScreenFriendClient.LOGGER.info(
						"[gametest] EMF absent or FreshAnimations missing - pack-sit section skipped");
			}

			ctx.runOnClient(minecraft -> {
				FriendConfig config = ConfigIO.get();
				config.presets.clear();
				config.mobs.clear();
				config.mobs.add(new dev.screenfriend.config.MobSpec());
				FriendManager.syncWithConfig();
			});

			// --- 27. The G-toggle must survive a world switch. Dismiss through
			// the real keybind here; the rejoin half runs in a second world
			// below, because JOIN is where the bug lived: it re-summons from
			// config.enabled, which a runtime-only dismissal never touched.
			ctx.getInput().pressKey(GLFW.GLFW_KEY_G);
			ctx.waitTicks(5);
			assertThat(ctx.computeOnClient(minecraft ->
							!FriendManager.isActive() && !ConfigIO.get().enabled),
					"the keybind dismissal must persist enabled=false");
		}

		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			world.getClientWorld().waitForChunksRender();
			ctx.waitTicks(20);
			assertThat(ctx.computeOnClient(minecraft -> !FriendManager.isActive()),
					"a friend dismissed by keybind must stay dismissed after a world switch");
			ctx.takeScreenshot("57_dismissed_after_rejoin");
			// The same key brings it back — proving the quiet HUD above is the
			// toggle holding, not a summon that broke between worlds.
			ctx.getInput().pressKey(GLFW.GLFW_KEY_G);
			ctx.waitTicks(5);
			assertThat(ctx.computeOnClient(minecraft ->
							FriendManager.isActive() && ConfigIO.get().enabled),
					"the keybind must summon again and persist enabled=true");
			ctx.takeScreenshot("58_resummoned_after_rejoin");
		}
	}

	/**
	 * The pitch currently posed on the friend's right leg, read off the shared
	 * model the renderer just drew it with. Entity models are singletons that
	 * keep whatever rotations were last applied, so this reports what actually
	 * reached the screen rather than what the mod intended.
	 */
	private static float rightLegPitch(net.minecraft.client.Minecraft minecraft) {
		net.minecraft.world.entity.LivingEntity entity =
				FriendManager.first().puppet().get();
		net.minecraft.client.renderer.entity.EntityRenderer<?, ?> renderer =
				minecraft.getEntityRenderDispatcher().getRenderer(entity);
		net.minecraft.client.model.Model<?> model =
				((net.minecraft.client.renderer.entity.LivingEntityRenderer<?, ?, ?>) renderer)
						.getModel();
		return ((net.minecraft.client.model.HumanoidModel<?>) model).rightLeg.xRot;
	}

	/** A left-button press at a point, for driving a screen's mouse handlers. */
	private static net.minecraft.client.input.MouseButtonEvent mouseAt(double x, double y) {
		return new net.minecraft.client.input.MouseButtonEvent(x, y,
				new net.minecraft.client.input.MouseButtonInfo(0, 0));
	}

	/**
	 * The mob list in the open customization panel — the first selection list
	 * the panel builds, and the only one above the preset block.
	 */
	private static net.minecraft.client.gui.components.AbstractSelectionList<?> mobList(
			net.minecraft.client.Minecraft minecraft) {
		for (net.minecraft.client.gui.components.events.GuiEventListener child
				: ((net.minecraft.client.gui.screens.Screen) minecraft.screen).children()) {
			if (child instanceof net.minecraft.client.gui.components.AbstractSelectionList<?> list) {
				return list;
			}
		}
		return null;
	}

	/** The mob-search box — the first text field the panel builds. */
	private static net.minecraft.client.gui.components.EditBox searchBox(
			net.minecraft.client.Minecraft minecraft) {
		for (net.minecraft.client.gui.components.events.GuiEventListener child
				: ((net.minecraft.client.gui.screens.Screen) minecraft.screen).children()) {
			if (child instanceof net.minecraft.client.gui.components.EditBox box) {
				return box;
			}
		}
		return null;
	}

	/**
	 * The first list in the open customization panel that has content beyond its
	 * own height, or null. Picking on "actually overflows" keeps a scrolling
	 * check from silently running against a list that has nowhere to scroll.
	 */
	private static net.minecraft.client.gui.components.AbstractSelectionList<?> scrollableList(
			net.minecraft.client.Minecraft minecraft) {
		if (!(minecraft.screen instanceof dev.screenfriend.screen.FriendCustomizeScreen screen)) {
			return null;
		}
		for (net.minecraft.client.gui.components.events.GuiEventListener child : screen.children()) {
			if (child instanceof net.minecraft.client.gui.components.AbstractSelectionList<?> list
					&& list.maxScrollAmount() > 0) {
				return list;
			}
		}
		return null;
	}

	/**
	 * The scene-bar button in the open customization panel whose label is
	 * exactly {@code label} (e.g. the page arrows "&lt;" / "&gt;"), or null if
	 * the panel isn't open or no such button exists. Labels in the scene bar are
	 * unique, so this reliably targets one control.
	 */
	private static net.minecraft.client.gui.components.Button sceneBarButton(
			net.minecraft.client.Minecraft minecraft, String label) {
		if (!(minecraft.screen instanceof dev.screenfriend.screen.FriendCustomizeScreen screen)) {
			return null;
		}
		for (net.minecraft.client.gui.components.events.GuiEventListener child : screen.children()) {
			if (child instanceof net.minecraft.client.gui.components.Button button
					&& button.getMessage().getString().equals(label)) {
				return button;
			}
		}
		return null;
	}

	private static boolean anyBarDisplaced() {
		return !HudOffsets.get(OffsetElement.HEARTS).isZero()
				|| !HudOffsets.get(OffsetElement.FOOD).isZero()
				|| !HudOffsets.get(OffsetElement.ARMOR).isZero();
	}

	private static boolean allBarsHome() {
		for (OffsetElement element : OffsetElement.values()) {
			if (!HudOffsets.get(element).isZero()) {
				return false;
			}
		}
		return true;
	}

	private static boolean itemEntityInWorld(net.minecraft.client.Minecraft minecraft) {
		for (Entity entity : minecraft.level.entitiesForRendering()) {
			if (entity instanceof ItemEntity) {
				return true;
			}
		}
		return false;
	}

	private static void assertThat(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
