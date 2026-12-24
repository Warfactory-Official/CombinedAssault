package com.wf.combinedassault.arch;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(packages = "com.wf.combinedassault",
        importOptions = {ImportOption.DoNotIncludeTests.class, ImportOption.DoNotIncludeJars.class})
class ClientDriverTest {
    @ArchTest
    static final ArchRule clientAsksForTheDriver = noClasses().that().resideInAPackage("..client..").should()
            .callMethodWhere(describe("getControllingPassenger()", call -> call.getName().equals("getControllingPassenger")))
            .because("a vehicle's getControllingPassenger() is null on the client; getDriver() is synced");
}
