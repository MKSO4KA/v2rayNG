package com.v2ray.ang.smartpool

/** Сеам-хранилище для JVM-тестов: MMKV в JVM недоступен. */
class InMemorySubUpdateStore : SubUpdateSharedStore {
    val values = LinkedHashMap<String, String>()
    var writes: Int = 0
        private set

    override fun read(key: String): String? = values[key]

    override fun write(key: String, value: String) {
        values[key] = value
        writes++
    }
}
