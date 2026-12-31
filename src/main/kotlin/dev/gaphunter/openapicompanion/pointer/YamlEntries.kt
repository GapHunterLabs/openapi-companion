package dev.gaphunter.openapicompanion.pointer

import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import org.jetbrains.yaml.psi.YAMLKeyValue
import org.jetbrains.yaml.psi.YAMLMapping

/**
 * Looks up a key of a YAML mapping. [YAMLMapping.getKeyValueByKey] reads every key each time, so a spec with thousands
 * of schemas and a ref to each one took minutes to check. Here the keys are read once per version of the file, as the
 * platform already does for JSON.
 */
object YamlEntries {

    /** The first entry called [key], as [YAMLMapping.getKeyValueByKey] gives. */
    fun find(mapping: YAMLMapping, key: String): YAMLKeyValue? = CachedValuesManager.getCachedValue(mapping) {
        val entries = HashMap<String, YAMLKeyValue>()
        for (entry in mapping.keyValues) entries.putIfAbsent(entry.keyText, entry)
        CachedValueProvider.Result.create(entries, mapping)
    }[key]
}
