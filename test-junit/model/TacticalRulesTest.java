package model;

import org.junit.jupiter.api.Test;

public class TacticalRulesTest {
  @Test
  public void facesAndTeamRules() {
    D13GameTests.targeted();
    D13TeamTests.targeted();
  }

  @Test
  public void allPairings() {
    D13ManualTeamTests.main(new String[0]);
  }
}
