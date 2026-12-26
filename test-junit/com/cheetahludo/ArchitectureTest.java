package com.cheetahludo;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks the MVC layers of docs/ARCHITECTURE.md in the compiled game.
 * The last test lists the packages that know each other in both directions. A new pair fails it.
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
        noClasses().that().resideInAnyPackage(BELOW_THE_SCREENS)
                .should().dependOnClassesThat().resideInAnyPackage(SCREEN_LIBRARIES).check(GAME);
    }

    @Test void onlyTheDatabaseLayerSpeaksSql() {
        noClasses().that().resideOutsideOfPackage("database")
                .should().dependOnClassesThat().resideInAnyPackage("java.sql", "javax.sql", "org.sqlite..").check(GAME);
    }

    @Test void theViewDoesNotReachTheDatabase() {
        noClasses().that().resideInAPackage("view")
                .should().dependOnClassesThat().resideInAnyPackage("database", "storage").check(GAME);
    }

    @Test void theViewDoesNotKnowTheController() {
        noClasses().that().resideInAPackage("view")
                .should().dependOnClassesThat().resideInAPackage("controller").check(GAME);
    }

    @Test void nothingDependsOnTheStartingClass() {
        noClasses().that().resideOutsideOfPackage(MAIN)
                .should().dependOnClassesThat().resideInAPackage(MAIN).check(GAME);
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
        assertEquals(new TreeSet<>(List.of("database <-> model", "database <-> security")), pairs);
    }

    private static JavaClass target(Dependency link) { return link.getTargetClass().getBaseComponentType(); }
}
