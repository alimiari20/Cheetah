package com.cheetahludo;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks the MVC layers of docs/ARCHITECTURE.md in the compiled game.
 * A rule states what the layers should be. Where the game departs from it today, the test names the exact class.
 * A new departure fails the test, and so does a repaired one until its line is removed here.
 */
class ArchitectureTest {
    private static final String MAIN = "com.cheetahludo";
    private static final String[] BELOW_THE_SCREENS = {"model", "database", "security", "storage"};
    private static final String[] SCREEN_LIBRARIES = {"java.awt..", "javax.swing.."};
    private static final JavaClasses GAME = new ClassFileImporter()
            .importUrl(Main.class.getProtectionDomain().getCodeSource().getLocation());

    @Test void theWholeGameIsRead() {
        var packages = new TreeSet<String>();
        for (JavaClass type : GAME) packages.add(type.getPackageName());
        assertEquals(Set.of(MAIN, "controller", "database", "model", "security", "storage", "view"), packages);
        assertTrue(GAME.size() > 300, "only " + GAME.size() + " classes were read");
    }

    @Test void theRulesAndTheStorageKnowNoScreenAndNoController() {
        noClasses().that().resideInAnyPackage(BELOW_THE_SCREENS)
                .should().dependOnClassesThat().resideInAnyPackage("view", "controller", MAIN).check(GAME);
    }

    @Test void everyScreenPartIsInTheView() {
        classes().that().areAssignableTo(java.awt.Component.class).should().resideInAPackage("view").check(GAME);
    }

    @Test void onlyTheViewDraws() {
        noClasses().that().resideOutsideOfPackage("view")
                .should().dependOnClassesThat().areAssignableTo(java.awt.Graphics.class).check(GAME);
    }

    @Test void theStorageHelperStandsAlone() {
        noClasses().that().resideInAPackage("storage")
                .should().dependOnClassesThat().resideInAnyPackage("model", "database", "security").check(GAME);
    }

    @Test void theRulesDoNotUseTheScreenLibraries() {
        departures(noClasses().that().resideInAnyPackage(BELOW_THE_SCREENS)
                        .should().dependOnClassesThat().resideInAnyPackage(SCREEN_LIBRARIES),
                "model.QuestionWorkbookStore -> java.awt",      // keeps the window alive while the questions are saved
                "model.QuestionWorkbookStore -> javax.swing",
                "model.ReplayRepository -> javax.swing");       // asks if it runs on the screen thread
    }

    @Test void onlyTheDatabaseLayerSpeaksSql() {
        departures(noClasses().that().resideOutsideOfPackage("database")
                        .should().dependOnClassesThat().resideInAnyPackage("java.sql", "javax.sql", "org.sqlite.."),
                "model.HistoryRepository -> java.sql",          // creates an SQLException
                "security.SecurityProjection -> java.sql");     // copies the sign-in events into the database
    }

    @Test void theViewDoesNotReachTheDatabase() {
        departures(noClasses().that().resideInAPackage("view")
                        .should().dependOnClassesThat().resideInAnyPackage("database", "storage"),
                "view.FamilySettings -> database",              // both save the player's preferences
                "view.Theme -> database");
    }

    @Test void theViewDoesNotKnowTheController() {
        departures(noClasses().that().resideInAPackage("view")
                        .should().dependOnClassesThat().resideInAPackage("controller"),
                "view.TutorialWindow -> controller");           // the clock of the tutorial film
    }

    @Test void nothingDependsOnTheStartingClass() {
        departures(noClasses().that().resideOutsideOfPackage(MAIN)
                        .should().dependOnClassesThat().resideInAPackage(MAIN),
                "controller.GameController -> com.cheetahludo"); // finds the file of the evaluation account
    }

    @Test void noOtherPackagesDependOnEachOther() {
        var links = new TreeSet<String>();
        for (JavaClass type : GAME)
            for (Dependency link : type.getDirectDependenciesFromSelf())
                if (GAME.contain(target(link).getName())) links.add(type.getPackageName() + " " + target(link).getPackageName());
        var pairs = new TreeSet<String>();
        for (String link : links) {
            String[] ends = link.split(" ");
            if (ends[0].compareTo(ends[1]) < 0 && links.contains(ends[1] + " " + ends[0])) pairs.add(ends[0] + " <-> " + ends[1]);
        }
        assertEquals(new TreeSet<>(List.of("com.cheetahludo <-> controller", "controller <-> view",
                "database <-> model", "database <-> security")), pairs);
    }

    private static void departures(ArchRule rule, String... known) {
        var found = new TreeSet<String>();
        rule.evaluate(GAME).handleViolations((violations, message) -> {
            for (Dependency link : violations) found.add(outer(link.getOriginClass()) + " -> " + root(target(link)));
        }, new Dependency[0]);
        assertEquals(new TreeSet<>(List.of(known)), found, rule.getDescription());
    }

    private static JavaClass target(Dependency link) { return link.getTargetClass().getBaseComponentType(); }

    private static String outer(JavaClass type) { return type.getName().replaceFirst("\\$.*", ""); }

    private static String root(JavaClass type) {
        return type.getPackageName().replaceFirst("^(java\\.awt|javax\\.swing)\\..*", "$1");
    }
}
