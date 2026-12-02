package app.nocturne.data

/** Map that forgets its oldest entries past [max], so session caches stop growing forever. */
class Lru<K, V>(private val max: Int, private val map: LinkedHashMap<K, V> = LinkedHashMap()) : MutableMap<K, V> by map {
    override fun put(key: K, value: V): V? {
        val old = map.remove(key)
        map[key] = value
        while (map.size > max) map.remove(map.keys.first())
        return old
    }

    override fun putAll(from: Map<out K, V>) = from.forEach { (k, v) -> put(k, v) }
}
