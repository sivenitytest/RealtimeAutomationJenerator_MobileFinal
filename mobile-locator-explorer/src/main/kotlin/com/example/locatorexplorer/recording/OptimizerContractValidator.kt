package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.LocatorKeyExtractor

object OptimizerContractValidator {

    fun validate(
        outcomes: List<OptimizerBlockClassifier.Outcome>,
        pages: List<FlowOptimizerResponseParser.ProposedPage>,
        testCode: String,
    ): List<String> {
        val warnings = mutableListOf<String>()

        val methodsByPage = pages.associate { page ->
            val name = OptimizerTestPageSync.normalizePageClassName(page.className)
            name to OptimizerPageStubDetector.parsePageMethods(page.source)
                .associate { it.name to normalizeBody(it.body) }
        }

        val bodyHashes = mutableMapOf<String, MutableList<String>>()
        methodsByPage.forEach { (page, methods) ->
            methods.forEach { (method, body) ->
                if (body.isBlank()) return@forEach
                bodyHashes.getOrPut(body) { mutableListOf() }.add("$page.$method")
            }
        }
        bodyHashes.filter { it.value.size > 1 }.forEach { (_, methods) ->
            if (OptimizerContractFirstSettings.WARN_ON_DUPLICATE_METHOD_BODIES) {
                warnings += "Duplicate page method bodies: ${methods.joinToString()}"
            }
        }

        methodsByPage.forEach { (page, methods) ->
            methods.forEach { (method, body) ->
                if (RecordedBlockLift.isDriverUtilityOnly(body) && !method.contains("keyboard", ignoreCase = true)) {
                    warnings += "$page.$method() body looks like keyboard utility only — check block mapping"
                }
            }
        }

        val varToClass = mutableMapOf<String, String>()
        Regex("""val\s+(\w+)\s*=\s*(\w+Page)\s*\(\s*driver\s*\)""")
            .findAll(testCode)
            .forEach { varToClass[it.groupValues[1]] = it.groupValues[2] }

        Regex("""(\w+)\.(\w+)\s*\(""")
            .findAll(testCode)
            .forEach { m ->
                val varName = m.groupValues[1]
                val method = m.groupValues[2]
                val className = varToClass[varName] ?: return@forEach
                val pageMethods = methodsByPage[className] ?: return@forEach
                if (method !in pageMethods) {
                    warnings += "Test calls $className.$method() but contract page defines: ${pageMethods.keys.sorted()}"
                }
            }

        val pageMethodOutcomes = outcomes.filterIsInstance<OptimizerBlockClassifier.Outcome.PageMethod>()
        pageMethodOutcomes.forEach { pm ->
            val page = OptimizerTestPageSync.normalizePageClassName(pm.pageClass)
            val body = methodsByPage[page]?.get(pm.methodName)
            if (body == null) {
                warnings += "Missing PAGE_FILE for ${pm.pageClass}.${pm.methodName}()"
            } else {
                val blockIds = LocatorKeyExtractor.resourceIdsFromText(pm.block).map {
                    LocatorKeyExtractor.simpleName(it).lowercase()
                }
                if (blockIds.isNotEmpty() && blockIds.none { id -> body.lowercase().contains(id) }) {
                    warnings += "${pm.pageClass}.${pm.methodName}() body may not match recording locators"
                }
            }
        }

        return warnings.distinct()
    }

    private fun normalizeBody(body: String): String =
        body.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("//") }
            .joinToString("\n")
}