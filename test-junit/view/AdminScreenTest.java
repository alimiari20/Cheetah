package view;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import controller.GameController;
import java.awt.GraphicsEnvironment;
import java.nio.file.Path;
import java.util.Random;
import javax.swing.JPasswordField;
import javax.swing.JTable;
import javax.swing.JTextField;
import model.BoardRepository;
import model.GameEngine;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import security.AdminAuthService;
import security.AdminAuthService.Factor;

/** The administrator at the real sign-in screens: password, then code, then the management pages. */
class AdminScreenTest {
    private static final String PASSWORD = "a password for this test", CODE = "a code for this test only", NEW_CODE = "another code for this test";
    private static final String TOOLS = "QUESTION MANAGEMENT";
    @TempDir Path home;
    private ScreenPlayer player;
    private AdminAuthService accounts;

    @BeforeEach
    void openTheGame() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        player = new ScreenPlayer(home);
        accounts = new AdminAuthService();
        accounts.provision(PASSWORD.toCharArray(), CODE.toCharArray());
        ScreenPlayer.get(() -> {
            new GameController(player.frame, new GameEngine(new BoardRepository()), player.history(), new Random(1)).start();
            player.frame.showMainMenu();
            return null;
        });
    }

    @AfterEach
    void closeTheGame() throws Exception {
        if (player != null) player.close();
    }

    @Test
    void passwordAndCodeOpenTheManagementPageAndLeavingClosesIt() throws Exception {
        signIn(CODE);
        player.await("the management page", () -> player.offers(TOOLS));
        player.press("PLAYER MODE");
        player.await("the menu", () -> player.offers("ADMIN LOGIN"));
        assertFalse(player.offers(TOOLS), "no administrator tools after signing out");
        player.press("ADMIN LOGIN");
        player.await("the password again", () -> passwordField() != null);
    }

    @Test
    void theRightPasswordAloneIsNotEnough() throws Exception {
        player.press("ADMIN LOGIN");
        enter(PASSWORD);
        player.awaitText("Attempts remaining: 5");
        enter(PASSWORD);                                       // the password again instead of the code
        player.awaitText("Incorrect code. Attempts remaining: 4");
        player.press("CANCEL");
        player.await("the menu", () -> player.offers("ADMIN LOGIN"));
        assertFalse(player.offers(TOOLS));
    }

    @Test
    void fiveWrongPasswordsLockTheSignInEvenForTheRightOne() throws Exception {
        player.press("ADMIN LOGIN");
        for (int left = 4; left >= 1; left--) {
            enter("wrong password " + left);
            player.awaitText("Incorrect password. Attempts remaining: " + left);
        }
        enter("wrong password 0");
        player.awaitText("Too many failed attempts. Try again in 5 minutes.");
        player.press("OK");
        player.press("ADMIN LOGIN");
        player.awaitText("Administrator authentication is locked. Try again in ");
        assertNull(ScreenPlayer.get(this::passwordField), "the right password is not even asked for");
        player.press("OK");
        assertTrue(accounts.attempts(Factor.PASSWORD).lockedSeconds() > 0);
        assertEquals(0, accounts.attempts(Factor.CODE).lockedSeconds(), "each step is locked by its own mistakes");
    }

    @Test
    void aChangedCodeReplacesTheOldOne() throws Exception {
        openAccount();
        player.press("Change Authentication Code");
        enter(PASSWORD);
        enterCode(CODE);
        typeNewCode(NEW_CODE, NEW_CODE);
        player.await("the account page", () -> player.offers("Change Authentication Code"));
        assertTrue(accounts.verify(Factor.CODE, NEW_CODE.toCharArray()));
        assertFalse(accounts.verify(Factor.CODE, CODE.toCharArray()));
    }

    @Test
    void aNewCodeThatIsRepeatedWronglyOrTooShortChangesNothing() throws Exception {
        openAccount();
        String[][] attempts = {{NEW_CODE, "something else entirely", "The Authentication Codes did not match."},
                {"short", "short", "Use an Authentication Code of 16 to 128 characters."},
                {PASSWORD, PASSWORD, "Choose a code different from the administrator password."}};
        for (String[] attempt : attempts) {
            player.press("Change Authentication Code");
            enter(PASSWORD);
            enterCode(CODE);
            typeNewCode(attempt[0], attempt[1]);
            player.awaitText(attempt[2]);
            player.press("OK");
            player.await("the account page", () -> player.offers("Change Authentication Code"));
        }
        assertTrue(accounts.verify(Factor.CODE, CODE.toCharArray()), "the old code still works");
    }

    @Test
    void aGeneratedCodeIsShownOnceAndWorks() throws Exception {
        openAccount();
        player.press("Generate a New Authentication Code");
        enter(PASSWORD);
        enterCode(CODE);
        player.awaitText("Save this code securely before closing this dialog.");
        String generated = ScreenPlayer.get(() -> ScreenPlayer.all(player.front(), JTextField.class).stream()
                .filter(field -> !field.isEditable()).findFirst().orElseThrow().getText());
        assertTrue(generated.matches("[0-9a-f]{32}"), "32 random characters");
        player.press("OK");
        player.await("the account page", () -> player.offers("Change Authentication Code"));
        assertFalse(ScreenPlayer.get(player::texts).contains(generated));
        assertTrue(accounts.verify(Factor.CODE, generated.toCharArray()));
    }

    @Test
    void changingTheCodeNeedsThePasswordAgain() throws Exception {
        openAccount();
        player.press("Change Authentication Code");
        player.await("the password", () -> passwordField() != null);
        player.press("CANCEL");
        player.await("the account page", () -> player.offers("Change Authentication Code"));
        assertTrue(accounts.verify(Factor.CODE, CODE.toCharArray()));
    }

    @Test
    void theAccountPageKeepsOnlyAValidEmail() throws Exception {
        openAccount();
        for (String[] step : new String[][] {{"someone@example.invalid", "Profile email saved."}, {"no address", "Enter a valid email address."}}) {
            ScreenPlayer.get(() -> { emailField().setText(step[0]); return null; });
            player.press("Save profile email");
            player.awaitText(step[1]);
        }
        player.press("CLOSE");
        player.press("ACCOUNT SETTINGS");
        player.await("the account page", () -> emailField() != null);
        assertEquals("someone@example.invalid", ScreenPlayer.get(() -> emailField().getText()));
    }

    @Test
    void theSecurityPagesTellTheLockoutRuleAndListTheSignIns() throws Exception {
        player.press("ADMIN LOGIN");
        enter("a wrong password");
        player.awaitText("Incorrect password. Attempts remaining: 4");
        enter(PASSWORD);
        enterCode(CODE);
        player.press("SECURITY SETTINGS");
        player.awaitText("5 failed attempts per credential lock that step for 5 minutes.");
        player.press("CLOSE");
        player.press("SECURITY DASHBOARD");
        player.await("the list of sign-ins", () -> player.shown(JTable.class).stream().anyMatch(table -> table.getRowCount() >= 3));
    }

    private void signIn(String code) throws Exception {
        player.press("ADMIN LOGIN");
        enter(PASSWORD);
        enterCode(code);
    }

    private void openAccount() throws Exception {
        signIn(CODE);
        player.press("ACCOUNT SETTINGS");
        player.await("the account page", () -> player.offers("Change Authentication Code"));
    }

    private void enterCode(String code) throws Exception {
        player.await("the code page", () -> passwordField() != null && player.texts().stream().anyMatch("Authentication Code"::equals));
        enter(code);
    }

    private void enter(String secret) throws Exception {
        player.await("an empty field", () -> passwordField() != null && passwordField().isEnabled() && player.offers("LOGIN"));
        ScreenPlayer.get(() -> { passwordField().setText(secret); return null; });
        player.press("LOGIN");
        player.await("the check", () -> passwordField() == null || passwordField().getPassword().length == 0);
    }

    private void typeNewCode(String code, String again) throws Exception {
        player.await("the new code page", () -> ScreenPlayer.all(player.front(), JPasswordField.class).size() == 2);
        ScreenPlayer.get(() -> {
            var fields = ScreenPlayer.all(player.front(), JPasswordField.class);
            fields.get(0).setText(code);
            fields.get(1).setText(again);
            return null;
        });
        player.press("OK");
    }

    private JPasswordField passwordField() {
        return ScreenPlayer.all(player.front(), JPasswordField.class).stream().filter(JPasswordField::isShowing).findFirst().orElse(null);
    }

    private JTextField emailField() {
        return ScreenPlayer.all(player.front(), JTextField.class).stream()
                .filter(field -> field.isShowing() && field.isEditable()).findFirst().orElse(null);
    }
}
