package com.example.locatorexplorer.jira

/**
 * Resolves JIRA custom field ids by display name (e.g. "Test Case Scenario").
 */
object JiraCustomFieldResolver {

    private val cacheBySite = mutableMapOf<String, Map<String, String>>()

    const val DEFAULT_TEST_CASE_SCENARIO_NAMES = "Test Case Scenario"

    fun fieldIdForName(
        siteBase: String,
        auth: JiraAuth,
        fieldName: String,
        overrideFieldId: String = "",
    ): String? {
        overrideFieldId.trim().takeIf { it.startsWith("customfield_", ignoreCase = true) }?.let { return it }
        val site = siteBase.trimEnd('/')
        val names = cacheBySite.getOrPut(site) { loadFieldMap(site, auth) }
        val key = fieldName.trim().lowercase()
        return names[key]
            ?: names.entries.firstOrNull { (name, _) ->
                name.contains(key) || key.contains(name)
            }?.value
    }

    fun testCaseScenarioFieldId(
        siteBase: String,
        auth: JiraAuth,
        overrideFieldId: String = "",
    ): String? = fieldIdForName(siteBase, auth, DEFAULT_TEST_CASE_SCENARIO_NAMES, overrideFieldId)

    private fun loadFieldMap(siteBase: String, auth: JiraAuth): Map<String, String> {
        val json = JiraRestClient.get(siteBase, "/rest/api/3/field", auth)
        val map = mutableMapOf<String, String>()
        val nameFirst = Regex(""""name"\s*:\s*"((?:\\.|[^"\\])*)"[\s\S]*?"id"\s*:\s*"(customfield_\d+)"""")
        val idFirst = Regex(""""id"\s*:\s*"(customfield_\d+)"[\s\S]*?"name"\s*:\s*"((?:\\.|[^"\\])*)"""")
        idFirst.findAll(json).forEach { m ->
            val id = m.groupValues[1]
            val name = unescape(m.groupValues[2]).trim().lowercase()
            if (name.isNotBlank()) map[name] = id
        }
        nameFirst.findAll(json).forEach { m ->
            val name = unescape(m.groupValues[1]).trim().lowercase()
            val id = m.groupValues[2]
            if (name.isNotBlank()) map.putIfAbsent(name, id)
        }
        return map
    }

    private fun unescape(value: String): String = value
        .replace("\\\"", "\"")
        .replace("\\\\", "\\")
}