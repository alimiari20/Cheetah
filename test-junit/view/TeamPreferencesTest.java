package view;

import static org.junit.Assert.*;

import database.*;
import java.util.*;
import java.util.prefs.*;
import org.junit.*;

public class TeamPreferencesTest {
  @Rule public org.junit.rules.TemporaryFolder folder = new org.junit.rules.TemporaryFolder();

  @Test
  public void settingsRestoreThroughSharedProfile() throws Exception {
    var p = Preferences.userRoot().node("cheetah-test-" + UUID.randomUUID());
    var db = new DatabaseManager(folder.newFolder().toPath());
    try {
      p.putBoolean("team.large", false);
      p.putBoolean("team.slow", true);
      p.putBoolean("team.music", true);
      p.putBoolean("team.sound", false);
      p.putBoolean("team.reduced", true);
      p.put("language", "he");
      FamilySettings.load(p);
      p.clear();
      FamilySettings.store(p);
      p.put("language", "he");
      ProfileSync.settings(db, p);
      p.clear();
      ProfileSync.settings(db, p);
      FamilySettings.load(p);
      assertTrue(FamilySettings.music && FamilySettings.slow && FamilySettings.reduced);
      assertFalse(FamilySettings.sound || FamilySettings.large);
      assertEquals("he", p.get("language", ""));
    } finally {
      p.removeNode();
      FamilySettings.load(Theme.preferences());
    }
  }
}
