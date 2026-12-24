package view;

import static org.junit.jupiter.api.Assertions.*;

import database.*;
import java.util.*;
import java.util.prefs.*;
import org.junit.jupiter.api.*;

public class TeamPreferencesTest {
  @org.junit.jupiter.api.io.TempDir java.nio.file.Path folder;

  @Test
  public void settingsRestoreThroughSharedProfile() throws Exception {
    var p = Preferences.userRoot().node("cheetah-test-" + UUID.randomUUID());
    var db = new DatabaseManager(folder);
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
