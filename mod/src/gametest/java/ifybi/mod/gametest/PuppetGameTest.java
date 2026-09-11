package ifybi.mod.gametest;

import java.util.Optional;

import ifybi.mod.puppet.PuppetBinding;
import ifybi.mod.puppet.Puppets;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;

/**
 * Layer 2 of the M0 puppet-control spike ({@code docs/m0/puppet-control.md}).
 *
 * <p>The structure {@code ifybi:puppet_house} holds two beds, two composters and
 * a lectern, all within the 48 blocks vanilla's {@code AcquirePoi} searches, plus
 * a watered wheat field. Each test binds a Puppet to <em>one</em> bed and
 * <em>one</em> composter and then asserts that vanilla never moves it to the
 * decoys.
 *
 * <p>The three tests each name their own test environment. The environments are
 * identical on purpose: the game-test framework batches by environment and runs
 * a batch's tests side by side in one level, and these tests drive the world
 * clock, so each one needs a batch to itself.
 */
public class PuppetGameTest {
	// Structure-relative positions; they must match puppet_house.snbt.
	private static final BlockPos BOUND_BED = new BlockPos(2, 1, 2);
	private static final BlockPos FREE_BED = new BlockPos(5, 1, 2);
	private static final BlockPos BOUND_COMPOSTER = new BlockPos(2, 1, 8);
	private static final BlockPos FREE_COMPOSTER = new BlockPos(5, 1, 8);
	private static final BlockPos FREE_LECTERN = new BlockPos(8, 1, 8);
	private static final BlockPos SPAWN = new BlockPos(5, 1, 5);

	private static final ResourceLocation FARMER = ResourceLocation.withDefaultNamespace("farmer");

	/**
	 * A Farmer Puppet keeps its bed and its composter through a work phase, a
	 * meeting phase, a night and a dawn, with a free bed, a free composter and a
	 * free lectern sitting a few blocks away the whole time. It also has to
	 * actually reach the composter by day and actually sleep in <em>its</em> bed
	 * at night.
	 */
	@GameTest(structure = "ifybi:puppet_house", environment = "ifybi:puppet", maxTicks = 2400, setupTicks = 20)
	public void puppetKeepsItsBedAndWorkstation(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		// No Town may be left running from an earlier test: a Town's dawn runs
		// Puppets.dawn over the whole level, which would re-check this
		// villager's binding and count a repair against this test's assertion.
		ifybi.mod.state.Towns.reset(level.getServer());
		Puppets.resetRepairs();

		BlockPos bed = helper.absolutePos(BOUND_BED);
		BlockPos composter = helper.absolutePos(BOUND_COMPOSTER);
		PoiManager poi = level.getPoiManager();

		// The decoys have to be real, free points of interest or the test proves
		// nothing.
		helper.assertTrue(poi.exists(helper.absolutePos(FREE_BED), holder -> holder.is(PoiTypes.HOME)),
				Component.literal("the second bed is not a point of interest"));
		helper.assertTrue(poi.exists(helper.absolutePos(FREE_COMPOSTER), holder -> holder.is(PoiTypes.FARMER)),
				Component.literal("the second composter is not a point of interest"));
		helper.assertTrue(poi.exists(helper.absolutePos(FREE_LECTERN), holder -> holder.is(PoiTypes.LIBRARIAN)),
				Component.literal("the lectern is not a point of interest"));

		Villager puppet = Puppets.spawn(level, helper.absolutePos(SPAWN),
				new PuppetBinding(Optional.of(bed), Optional.of(composter), Optional.of(FARMER), false),
				"Test Farmer");

		Runnable stillBound = () -> {
			assertMemory(helper, puppet, MemoryModuleType.HOME, bed, "bed");
			assertMemory(helper, puppet, MemoryModuleType.JOB_SITE, composter, "workstation");
			helper.assertTrue(puppet.getVillagerData().profession().is(VillagerProfession.FARMER),
					Component.literal("Puppet is no longer a farmer: " + Puppets.describe(puppet)));
			helper.assertFalse(puppet.isBaby(), Component.literal("Puppet turned into a baby"));
		};

		stillBound.run();

		helper.startSequence()
				// Work: 2000 to 9000 on the villager schedule.
				.thenExecute(() -> helper.setDayTime(2200))
				.thenWaitUntil(() -> helper.assertTrue(
						puppet.blockPosition().distSqr(composter) <= 16,
						Component.literal("Puppet never reached its workstation: " + Puppets.describe(puppet))))
				.thenExecute(stillBound)
				// Meeting.
				.thenExecute(() -> helper.setDayTime(9500))
				.thenIdle(120)
				.thenExecute(stillBound)
				// Night: it must sleep in the bed the mod gave it, not the other one.
				.thenExecute(() -> helper.setDayTime(13000))
				.thenWaitUntil(() -> helper.assertTrue(
						bed.equals(puppet.getSleepingPos().orElse(null)),
						Component.literal("Puppet is not asleep in its bound bed: " + Puppets.describe(puppet))))
				.thenExecute(stillBound)
				// Dawn: the mod's dawn pass runs, and must find nothing to fix.
				.thenExecute(() -> helper.setDayTime(24000))
				.thenIdle(120)
				.thenExecute(stillBound)
				.thenExecute(() -> {
					helper.assertValueEqual(0, Puppets.repairs(),
							Component.literal("dawn repairs (0 means vanilla never moved the binding)"));
					// Nothing took the decoys, and the Puppet is holding its own
					// two tickets, which is what locks other villagers out.
					helper.assertValueEqual(0, freeTickets(level, bed), Component.literal("free tickets on the bound bed"));
					helper.assertValueEqual(0, freeTickets(level, composter),
							Component.literal("free tickets on the bound workstation"));
					helper.assertValueEqual(1, freeTickets(level, helper.absolutePos(FREE_BED)),
							Component.literal("free tickets on the second bed"));
					helper.assertValueEqual(1, freeTickets(level, helper.absolutePos(FREE_COMPOSTER)),
							Component.literal("free tickets on the second composter"));
				})
				.thenSucceed();
	}

	/**
	 * A child Puppet stays a baby. The age is pushed to within a tick of growing
	 * up and the dawn pass is run: vanilla would age it out, the mod pins it
	 * back. The child keeps its bed, never takes a profession, and is never a
	 * nitwit.
	 */
	@GameTest(structure = "ifybi:puppet_house", environment = "ifybi:puppet_child", maxTicks = 1200, setupTicks = 20)
	public void childStaysABaby(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		// No Town may be left running from an earlier test: a Town's dawn runs
		// Puppets.dawn over the whole level, which would re-check this
		// villager's binding and count a repair against this test's assertion.
		ifybi.mod.state.Towns.reset(level.getServer());
		Puppets.resetRepairs();

		BlockPos bed = helper.absolutePos(BOUND_BED);
		Villager child = Puppets.spawn(level, helper.absolutePos(SPAWN),
				new PuppetBinding(Optional.of(bed), Optional.empty(), Optional.empty(), true),
				"Test Child");

		helper.assertTrue(child.isBaby(), Component.literal("Puppet child did not spawn as a baby"));
		helper.assertValueEqual(Puppets.CHILD_AGE, child.getAge(), Component.literal("child age at spawn"));

		Runnable stillAChild = () -> {
			helper.assertTrue(child.isBaby(),
					Component.literal("Puppet child grew up: " + Puppets.describe(child)));
			helper.assertTrue(child.getVillagerData().profession().is(VillagerProfession.NONE),
					Component.literal("Puppet child took a profession: " + Puppets.describe(child)));
			assertMemory(helper, child, MemoryModuleType.HOME, bed, "bed");
		};

		helper.startSequence()
				.thenExecute(() -> helper.setDayTime(3200)) // the baby schedule's play phase
				.thenIdle(120)
				.thenExecute(stillAChild)
				.thenExecute(() -> {
					// One tick from growing up. Without the dawn pin, vanilla's
					// AgeableMob#aiStep would call ageBoundaryReached here.
					child.setAge(-1);
					Puppets.dawn(level);
				})
				.thenIdle(40)
				.thenExecute(() -> {
					helper.assertTrue(child.getAge() <= Puppets.CHILD_AGE + 40,
							Component.literal("the dawn pass did not re-pin the child's age: " + child.getAge()));
					stillAChild.run();
				})
				// Night: a child sleeps in its own bed too.
				.thenExecute(() -> helper.setDayTime(13000))
				.thenWaitUntil(() -> helper.assertTrue(
						bed.equals(child.getSleepingPos().orElse(null)),
						Component.literal("Puppet child is not asleep in its bound bed: " + Puppets.describe(child))))
				.thenExecute(stillAChild)
				.thenSucceed();
	}

	/**
	 * Breeding and trading are off for tagged villagers only. The control is an
	 * untagged villager standing next to the Puppet with the same bread in its
	 * inventory.
	 */
	@GameTest(structure = "ifybi:puppet_house", environment = "ifybi:puppet_market", maxTicks = 200, setupTicks = 20)
	public void breedingAndTradingAreOffForPuppetsOnly(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();

		Villager puppet = Puppets.spawn(level, helper.absolutePos(SPAWN),
				new PuppetBinding(Optional.of(helper.absolutePos(BOUND_BED)),
						Optional.of(helper.absolutePos(BOUND_COMPOSTER)), Optional.of(FARMER), false),
				"Test Farmer");

		Villager control = EntityType.VILLAGER.create(level, EntitySpawnReason.COMMAND);
		control.snapTo(helper.absolutePos(SPAWN).getX() + 1.5, helper.absolutePos(SPAWN).getY(),
				helper.absolutePos(SPAWN).getZ() + 0.5, 0.0F, 0.0F);
		level.addFreshEntity(control);
		control.setVillagerData(control.getVillagerData().withProfession(level.registryAccess(),
				VillagerProfession.FARMER));

		// Vanilla breeds at 12 food points; three bread is exactly 12.
		puppet.getInventory().addItem(new ItemStack(Items.BREAD, 3));
		control.getInventory().addItem(new ItemStack(Items.BREAD, 3));

		helper.assertFalse(puppet.canBreed(),
				Component.literal("a Puppet with a full larder still wants to breed"));
		helper.assertTrue(control.canBreed(),
				Component.literal("the untagged control villager cannot breed, so the test proves nothing"));

		// Deprecated for removal with no supported replacement; see the note in
		// WorldGameTest. makeMockPlayer(GameType) would do here, but the two
		// call sites should go together the day one is replaceable.
		Player player = helper.makeMockServerPlayerInLevel();
		InteractionResult onPuppet = UseEntityCallback.EVENT.invoker()
				.interact(player, level, InteractionHand.MAIN_HAND, puppet, null);
		InteractionResult onControl = UseEntityCallback.EVENT.invoker()
				.interact(player, level, InteractionHand.MAIN_HAND, control, null);

		helper.assertTrue(onPuppet != InteractionResult.PASS,
				Component.literal("a player's right click on a Puppet was not cancelled, so the trade screen opens"));
		helper.assertTrue(onControl == InteractionResult.PASS,
				Component.literal("the untagged control villager was blocked too"));

		// The tag is what carries the link, and it is a vanilla scoreboard tag,
		// so it is in the entity's saved data.
		helper.assertTrue(puppet.getTags().contains(Puppets.TAG), Component.literal("Puppet lost its tag"));
		helper.assertFalse(Puppets.isPuppet(control), Component.literal("the control villager was tagged"));

		helper.succeed();
	}

	/**
	 * A bed left with {@code occupied=true} and nobody in it — what an unclean
	 * shutdown leaves behind — evicts its Puppet the first night after the
	 * restart, because {@code ValidateNearbyPoi} in the REST package erases HOME
	 * and releases the ticket. The dawn pass has to clear the flag and put both
	 * back. This is the one vanilla behaviour the POI ticket does not stop.
	 */
	@GameTest(structure = "ifybi:puppet_house", environment = "ifybi:puppet_stale_bed",
			maxTicks = 2400, setupTicks = 20)
	public void aStaleOccupiedBedIsRepairedAtDawn(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		// No Town may be left running from an earlier test: a Town's dawn runs
		// Puppets.dawn over the whole level, which would re-check this
		// villager's binding and count a repair against this test's assertion.
		ifybi.mod.state.Towns.reset(level.getServer());
		Puppets.resetRepairs();

		BlockPos bed = helper.absolutePos(BOUND_BED);
		BlockPos composter = helper.absolutePos(BOUND_COMPOSTER);
		Villager puppet = Puppets.spawn(level, helper.absolutePos(SPAWN),
				new PuppetBinding(Optional.of(bed), Optional.of(composter), Optional.of(FARMER), false),
				"Test Farmer");

		helper.startSequence()
				.thenExecute(() -> {
					level.setBlock(bed, level.getBlockState(bed).setValue(BedBlock.OCCUPIED, Boolean.TRUE),
							Block.UPDATE_ALL);
					helper.setDayTime(13000);
				})
				// Vanilla evicts it: this is the failure the mod has to repair.
				.thenWaitUntil(() -> helper.assertTrue(
						puppet.getBrain().getMemory(MemoryModuleType.HOME).isEmpty(),
						Component.literal("vanilla did not evict the Puppet from a bed flagged occupied, "
								+ "so this test no longer proves anything")))
				.thenExecute(() -> Puppets.dawn(level))
				.thenExecute(() -> {
					assertMemory(helper, puppet, MemoryModuleType.HOME, bed, "bed");
					helper.assertFalse(level.getBlockState(bed).getValue(BedBlock.OCCUPIED),
							Component.literal("the dawn pass left the bed flagged occupied"));
					helper.assertTrue(Puppets.repairs() > 0,
							Component.literal("the dawn pass did not count the repair"));
				})
				// And it stays put: it must actually get into that bed.
				.thenWaitUntil(() -> helper.assertTrue(
						bed.equals(puppet.getSleepingPos().orElse(null)),
						Component.literal("Puppet did not sleep in the repaired bed: " + Puppets.describe(puppet))))
				.thenSucceed();
	}

	private static void assertMemory(GameTestHelper helper, Villager villager,
			net.minecraft.world.entity.ai.memory.MemoryModuleType<GlobalPos> memory, BlockPos expected, String what) {
		GlobalPos actual = villager.getBrain().getMemory(memory).orElse(null);
		helper.assertTrue(actual != null && actual.pos().equals(expected),
				Component.literal("Puppet's " + what + " memory is " + (actual == null ? "gone" : actual.pos())
						+ ", expected " + expected + "; " + Puppets.describe(villager)));
	}

	@SuppressWarnings("deprecation")
	private static int freeTickets(ServerLevel level, BlockPos pos) {
		return level.getPoiManager().getFreeTickets(pos);
	}
}
