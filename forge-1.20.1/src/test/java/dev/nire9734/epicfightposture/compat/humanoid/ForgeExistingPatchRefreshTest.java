package dev.nire9734.epicfightposture.compat.humanoid;

import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ForgeExistingPatchRefreshTest {
    private static final Attribute HEALTH = new RangedAttribute("test.health", 20.0, 0.0, 1024.0).setSyncable(true);
    private static final Attribute WEIGHT = new RangedAttribute("test.weight", 0.0, 0.0, 1024.0).setSyncable(true);
    private static final UUID MOD_ID = UUID.fromString("11111111-2222-3333-4444-555555555555");

    private static Field findField(Class<?> type) {
        Field found = null;
        for (Field f : AttributeMap.class.getDeclaredFields()) {
            if (f.getType() == type) {
                if (found != null) {
                    throw new IllegalStateException("Ambiguous field of type " + type.getName());
                }
                found = f;
            }
        }
        if (found == null) {
            throw new IllegalStateException("Missing field of type " + type.getName());
        }
        found.setAccessible(true);
        return found;
    }

    @SuppressWarnings("unchecked")
    @Test
    void rollbackRemovesCreatedWeightAndDirtyEntryWhilePreservingUnrelatedState() throws Exception {
        Field supplierField = findField(AttributeSupplier.class);
        Field instancesField = findField(Map.class);
        Field dirtyField = findField(Set.class);

        AttributeSupplier original = AttributeSupplier.builder().add(HEALTH, 50.0).build();
        AttributeSupplier wrapped = AttributeSupplier.builder().add(HEALTH, 50.0).add(WEIGHT, 0.0).build();
        AttributeMap map = new AttributeMap(original);
        Map<Attribute, AttributeInstance> instances = (Map<Attribute, AttributeInstance>) instancesField.get(map);
        Set<AttributeInstance> dirty = (Set<AttributeInstance>) dirtyField.get(map);

        // Pre-existing unrelated dirty attribute with modifier must survive rollback untouched.
        AttributeInstance health = map.getInstance(HEALTH);
        health.setBaseValue(75.0);
        health.addTransientModifier(new AttributeModifier(MOD_ID, "unrelated", 5.0, AttributeModifier.Operation.ADDITION));

        // Simulate wrapping supplier and failing after onJoinWorld mutated WEIGHT.
        supplierField.set(map, wrapped);
        ForgeExistingPatchRefresh.AttributeSnapshot snapshot = new ForgeExistingPatchRefresh.AttributeSnapshot(
                map, original, true, WEIGHT, instances, dirty, false, null, Double.NaN, false);

        AttributeInstance createdWeight = map.getInstance(WEIGHT);
        createdWeight.setBaseValue(123.45);
        assertTrue(instances.containsKey(WEIGHT));
        assertTrue(dirty.contains(createdWeight));

        snapshot.restore(supplierField);

        assertSame(original, supplierField.get(map));
        assertFalse(instances.containsKey(WEIGHT));
        assertFalse(dirty.contains(createdWeight));
        assertEquals(75.0, map.getBaseValue(HEALTH));
        assertEquals(80.0, map.getValue(HEALTH));
        assertTrue(dirty.contains(health));
    }

    @SuppressWarnings("unchecked")
    @Test
    void rollbackRestoresExistingZeroWeightBaseWithoutDroppingModifiersOrDirtyFlag() throws Exception {
        Field supplierField = findField(AttributeSupplier.class);
        Field instancesField = findField(Map.class);
        Field dirtyField = findField(Set.class);

        AttributeSupplier supplier = AttributeSupplier.builder().add(HEALTH, 20.0).add(WEIGHT, 0.0).build();
        AttributeMap map = new AttributeMap(supplier);
        Map<Attribute, AttributeInstance> instances = (Map<Attribute, AttributeInstance>) instancesField.get(map);
        Set<AttributeInstance> dirty = (Set<AttributeInstance>) dirtyField.get(map);

        AttributeInstance existingWeight = map.getInstance(WEIGHT);
        existingWeight.addTransientModifier(new AttributeModifier(MOD_ID, "keep-me", 7.0, AttributeModifier.Operation.ADDITION));
        dirty.clear(); // simulate clean pre-existing WEIGHT with baseValue == 0.0

        ForgeExistingPatchRefresh.AttributeSnapshot snapshot = new ForgeExistingPatchRefresh.AttributeSnapshot(
                map, supplier, false, WEIGHT, instances, dirty, true, existingWeight, 0.0, false);

        // Simulate onJoinWorld setting WEIGHT base value and marking it dirty before throwing.
        existingWeight.setBaseValue(99.9);
        assertTrue(dirty.contains(existingWeight));

        snapshot.restore(supplierField);

        assertSame(supplier, supplierField.get(map));
        assertSame(existingWeight, instances.get(WEIGHT));
        assertEquals(0.0, existingWeight.getBaseValue());
        assertEquals(7.0, existingWeight.getValue());
        assertFalse(dirty.contains(existingWeight));
    }

    @SuppressWarnings("unchecked")
    @Test
    void rollbackKeepsPreviouslyDirtyFlagOnExistingWeight() throws Exception {
        Field supplierField = findField(AttributeSupplier.class);
        Field instancesField = findField(Map.class);
        Field dirtyField = findField(Set.class);

        AttributeSupplier supplier = AttributeSupplier.builder().add(WEIGHT, 0.0).build();
        AttributeMap map = new AttributeMap(supplier);
        Map<Attribute, AttributeInstance> instances = (Map<Attribute, AttributeInstance>) instancesField.get(map);
        Set<AttributeInstance> dirty = (Set<AttributeInstance>) dirtyField.get(map);

        AttributeInstance existingWeight = map.getInstance(WEIGHT);
        existingWeight.setBaseValue(0.0); // marks dirty before snapshot
        dirty.add(existingWeight);

        ForgeExistingPatchRefresh.AttributeSnapshot snapshot = new ForgeExistingPatchRefresh.AttributeSnapshot(
                map, supplier, false, WEIGHT, instances, dirty, true, existingWeight, 0.0, true);

        existingWeight.setBaseValue(250.0);
        snapshot.restore(supplierField);

        assertEquals(0.0, existingWeight.getBaseValue());
        assertTrue(dirty.contains(existingWeight));
    }
}
