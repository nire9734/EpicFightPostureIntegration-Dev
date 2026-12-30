package dev.nire9734.epicfightposture.neoforge.compat;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NeoForgeExistingPatchRefreshTest {
    private static final Holder<Attribute> HEALTH = Holder.direct(
            new RangedAttribute("test.health", 20.0, 0.0, 1024.0).setSyncable(true));
    private static final Holder<Attribute> WEIGHT = Holder.direct(
            new RangedAttribute("test.weight", 0.0, 0.0, 1024.0).setSyncable(true));
    private static final ResourceLocation MOD_ID = ResourceLocation.fromNamespaceAndPath("efpi_test", "unrelated");

    @Test
    void captureAndEnsureWeightWrapsMissingAttributeAndRollsBackAtomically() {
        AttributeSupplier original = AttributeSupplier.builder().add(HEALTH, 50.0).build();
        AttributeMap map = new AttributeMap(original);
        assertFalse(map.hasAttribute(WEIGHT));

        // Pre-existing unrelated mutation & modifier must survive rollback untouched.
        AttributeInstance health = map.getInstance(HEALTH);
        health.setBaseValue(75.0);
        health.addTransientModifier(new AttributeModifier(MOD_ID, 5.0, AttributeModifier.Operation.ADD_VALUE));

        NeoForgeExistingPatchRefresh.AttributeSnapshot snapshot =
                NeoForgeExistingPatchRefresh.captureAndEnsureWeight(map, WEIGHT);
        assertNotNull(snapshot);
        assertTrue(map.hasAttribute(WEIGHT));

        AttributeInstance createdWeight = map.getInstance(WEIGHT);
        createdWeight.setBaseValue(140.0);
        assertTrue(map.getAttributesToSync().contains(createdWeight));
        assertTrue(map.getAttributesToUpdate().contains(createdWeight));

        snapshot.restore();

        assertFalse(map.hasAttribute(WEIGHT));
        assertFalse(map.getAttributesToSync().contains(createdWeight));
        assertFalse(map.getAttributesToUpdate().contains(createdWeight));
        assertEquals(75.0, map.getBaseValue(HEALTH));
        assertEquals(80.0, map.getValue(HEALTH));
        assertTrue(map.getAttributesToSync().contains(health));
    }

    @Test
    void captureAndEnsureWeightSnapshotsExistingZeroWeightAndRestoresBaseAndSyncState() {
        // M-17: existing WEIGHT with baseValue == 0.0 must still be captured & restored on failure,
        // preserving pre-existing modifiers and dirty flags.
        AttributeSupplier supplier = AttributeSupplier.builder().add(HEALTH, 20.0).add(WEIGHT, 0.0).build();
        AttributeMap map = new AttributeMap(supplier);
        AttributeInstance existingWeight = map.getInstance(WEIGHT);
        existingWeight.addTransientModifier(new AttributeModifier(MOD_ID, 7.0, AttributeModifier.Operation.ADD_VALUE));
        map.getAttributesToSync().clear();
        map.getAttributesToUpdate().clear();

        NeoForgeExistingPatchRefresh.AttributeSnapshot snapshot =
                NeoForgeExistingPatchRefresh.captureAndEnsureWeight(map, WEIGHT);
        assertNotNull(snapshot);

        // Simulate onJoinWorld mutating WEIGHT baseValue and marking sync/update sets before throwing.
        existingWeight.setBaseValue(95.0);
        assertTrue(map.getAttributesToSync().contains(existingWeight));
        assertTrue(map.getAttributesToUpdate().contains(existingWeight));

        snapshot.restore();

        assertEquals(0.0, map.getBaseValue(WEIGHT));
        assertEquals(7.0, map.getValue(WEIGHT)); // pre-existing modifier preserved
        assertFalse(map.getAttributesToSync().contains(existingWeight));
        assertFalse(map.getAttributesToUpdate().contains(existingWeight));
    }

    @Test
    void captureAndEnsureWeightRestoresPreExistingSyncFlagEvenIfClearedBeforeFailure() {
        // M-17R: symmetric restoration must re-add lost pre-existing sync/update flags.
        AttributeSupplier supplier = AttributeSupplier.builder().add(HEALTH, 20.0).add(WEIGHT, 0.0).build();
        AttributeMap map = new AttributeMap(supplier);
        AttributeInstance existingWeight = map.getInstance(WEIGHT);
        map.getAttributesToSync().add(existingWeight);
        map.getAttributesToUpdate().add(existingWeight);

        NeoForgeExistingPatchRefresh.AttributeSnapshot snapshot =
                NeoForgeExistingPatchRefresh.captureAndEnsureWeight(map, WEIGHT);
        assertNotNull(snapshot);
        existingWeight.setBaseValue(42.0);
        map.getAttributesToSync().clear();
        map.getAttributesToUpdate().clear();

        assertTrue(snapshot.restore());
        assertEquals(0.0, map.getBaseValue(WEIGHT));
        assertTrue(map.getAttributesToSync().contains(existingWeight));
        assertTrue(map.getAttributesToUpdate().contains(existingWeight));
    }

    @Test
    void restoreReportsFalseAndContinuesRemainingStepsWhenOneStepThrows() {
        // M-19R1: failure in one restore step must return false AND still restore remaining state.
        AttributeSupplier supplier = AttributeSupplier.builder().add(HEALTH, 20.0).add(WEIGHT, 0.0).build();
        AttributeMap map = new AttributeMap(supplier);
        AttributeInstance existingWeight = map.getInstance(WEIGHT);
        existingWeight.setBaseValue(55.0);

        java.util.Set<AttributeInstance> throwingSync = new java.util.AbstractSet<>() {
            @Override public boolean add(AttributeInstance e) { throw new IllegalStateException("injected sync failure"); }
            @Override public boolean remove(Object o) { throw new IllegalStateException("injected sync failure"); }
            @Override public java.util.Iterator<AttributeInstance> iterator() { return java.util.Collections.emptyIterator(); }
            @Override public int size() { return 0; }
        };
        java.util.Set<AttributeInstance> updateSet = new java.util.HashSet<>();
        updateSet.add(existingWeight);

        var snapshot = new NeoForgeExistingPatchRefresh.AttributeSnapshot(
                map, supplier, false, WEIGHT,
                java.util.Map.of(WEIGHT, existingWeight),
                throwingSync, updateSet,
                true, existingWeight, 0.0, false, false
        );

        assertFalse(snapshot.restore());
        // Even though toSync.remove threw, baseValue AND toUpdate cleanup MUST have completed.
        assertEquals(0.0, existingWeight.getBaseValue());
        assertFalse(updateSet.contains(existingWeight));
    }
}
