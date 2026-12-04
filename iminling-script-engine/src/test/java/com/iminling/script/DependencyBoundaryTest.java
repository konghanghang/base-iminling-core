package com.iminling.script;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;

import org.junit.jupiter.api.Test;

/** 引擎需要能在不同 Spring、Jackson 和 Java 版本的宿主中复用。 */
class DependencyBoundaryTest {
    private final JavaClasses classes =
            new ClassFileImporter()
                    .withImportOption(new ImportOption.DoNotIncludeTests())
                    .importPackages("com.iminling.script");

    @Test
    void engineDoesNotDependOnHostFrameworks() {
        noClasses()
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(
                        "org.springframework..",
                        "tools.jackson..",
                        "com.fasterxml.jackson..",
                        "com.iminling.common..",
                        "com.iminling.web..")
                .check(classes);
    }

    @Test
    void publicContractsDoNotUseRecords() {
        noClasses()
                .that()
                .resideInAnyPackage("com.iminling.script.api", "com.iminling.script.spi")
                .should(
                        com.tngtech.archunit.lang.conditions.ArchConditions.be(
                                com.tngtech.archunit.base.DescribedPredicate.describe(
                                        "record", JavaClass::isRecord)))
                .check(classes);
    }
}
