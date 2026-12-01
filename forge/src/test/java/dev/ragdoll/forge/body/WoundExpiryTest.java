package dev.ragdoll.forge.body;
import net.minecraft.nbt.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class WoundExpiryTest {
 @Test void onlyExpiredWoundsAreRemovedAndBloodIsPreserved() {
  ListTag marks=new ListTag();
  for(String kind:new String[]{"gun","arrow","slash",""}) {var t=new CompoundTag();t.putString("Kind",kind);t.putLong("Born",100);marks.add(t);}
  assertEquals(0,BloodMarks.prune(marks,2499));
  var fresh=new CompoundTag();fresh.putString("Kind","gun");fresh.putLong("Born",2400);marks.add(fresh);
  assertEquals(3,BloodMarks.prune(marks,2500));assertEquals(2,marks.size());
  assertEquals("",marks.getCompound(0).getString("Kind"));assertEquals("gun",marks.getCompound(1).getString("Kind"));
 }
}
