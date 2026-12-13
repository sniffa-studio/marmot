package marmot.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ArchitectureTest {

    private static JavaClasses classes;

    @BeforeAll
    static void importClasses() {
        classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("marmot");
    }

    @Test
    void theDomainKnowsNothingAroundIt() {
        noClasses()
                .that()
                .resideInAPackage("marmot.domain..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(
                        "marmot.adapter..", "marmot.api..", "marmot.bootstrap..", "marmot.local..", "io.javalin..")
                .check(classes);
    }

    @Test
    void onlyTheEdgesKnowTheHttpServer() {
        noClasses()
                .that()
                .resideOutsideOfPackages("marmot.api..", "marmot.bootstrap..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage("io.javalin..")
                .check(classes);
    }

    @Test
    void theApplicationCoreDoesNotReachIntoAdapters() {
        noClasses()
                .that()
                .resideInAPackage("marmot.application..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage("marmot.adapter..", "marmot.api..", "marmot.local..")
                .check(classes);
    }
}
