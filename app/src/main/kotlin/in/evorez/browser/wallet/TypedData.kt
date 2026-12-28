package `in`.evorez.browser.wallet

import java.math.BigInteger
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * EIP-712 typed-data hashing (v4). The encoding follows the spec exactly:
 * type strings list referenced structs alphabetically after the main type,
 * structs hash recursively, arrays hash the concatenation of their elements,
 * and dynamic values (string/bytes/arrays/structs) are replaced by their hash.
 * Validated against the spec's Ether Mail example in WalletCryptoTest.
 */
internal class TypedData(raw: String) {
    private val root: JsonObject = Json.parseToJsonElement(raw).jsonObject
    val domain: JsonObject = root["domain"]?.jsonObject ?: JsonObject(emptyMap())
    val primaryType: String = root["primaryType"]?.jsonPrimitive?.contentOrNull
        ?: throw IllegalArgumentException("Typed data has no primaryType")
    val message: JsonObject = root["message"]?.jsonObject
        ?: throw IllegalArgumentException("Typed data has no message")
    private val types: Map<String, List<Field>> = run {
        val declared = root["types"]?.jsonObject ?: JsonObject(emptyMap())
        declared.mapValues { (_, value) ->
            value.jsonArray.map { field ->
                val obj = field.jsonObject
                Field(
                    name = obj["name"]?.jsonPrimitive?.contentOrNull ?: throw IllegalArgumentException("Field without a name"),
                    type = obj["type"]?.jsonPrimitive?.contentOrNull ?: throw IllegalArgumentException("Field ${obj["name"]} without a type"),
                )
            }
        }
    }

    data class Field(val name: String, val type: String)

    val domainName: String? = domain["name"]?.jsonPrimitive?.contentOrNull
    val domainChainId: String? = domain["chainId"]?.let { primitiveText(it) }

    fun digest(): ByteArray =
        Keccak256.hash(byteArrayOf(0x19, 0x01) + domainSeparator() + hashStruct(primaryType, message, types))

    private fun domainSeparator(): ByteArray {
        val names = listOf("name", "version", "chainId", "verifyingContract", "salt").filter { it in domain }
        val domainTypes = mapOf(
            "EIP712Domain" to names.map { name ->
                Field(name, when (name) {
                    "name", "version" -> "string"
                    "chainId" -> "uint256"
                    "verifyingContract" -> "address"
                    else -> "bytes32"
                })
            },
        )
        return hashStruct("EIP712Domain", domain, domainTypes)
    }

    private fun hashStruct(name: String, data: JsonObject, types: Map<String, List<Field>>): ByteArray {
        val fields = types[name] ?: throw IllegalArgumentException("Unknown type $name")
        val out = ArrayList<ByteArray>()
        out.add(Keccak256.hash(encodeType(name, types).toByteArray(Charsets.UTF_8)))
        for (field in fields) {
            val value = data[field.name] ?: throw IllegalArgumentException("$name is missing ${field.name}")
            out.add(encodeValue(field.type, value, types))
        }
        return Keccak256.hash(out.fold(ByteArray(0)) { acc, part -> acc + part })
    }

    private fun encodeType(name: String, types: Map<String, List<Field>>): String {
        val seen = linkedSetOf(name)
        fun collect(type: String) {
            val base = baseType(type)
            if (base in types && seen.add(base)) types[base]?.forEach { collect(it.type) }
        }
        types[name]?.forEach { collect(it.type) }
        val builder = StringBuilder()
        builder.append(encodeSingle(name, types))
        for (dependency in seen.drop(1).sorted()) builder.append(encodeSingle(dependency, types))
        return builder.toString()
    }

    private fun encodeSingle(name: String, types: Map<String, List<Field>>): String =
        types[name]?.joinToString(",", prefix = "$name(", postfix = ")") { "${it.type} ${it.name}" }
            ?: throw IllegalArgumentException("Unknown type $name")

    private fun baseType(type: String): String =
        if (type.endsWith("]")) type.substringBeforeLast("[") else type

    private fun encodeValue(type: String, value: JsonElement, types: Map<String, List<Field>>): ByteArray {
        if (type.endsWith("]")) {
            val base = baseType(type)
            val joined = value.jsonArray.fold(ByteArray(0)) { acc, item -> acc + encodeValue(base, item, types) }
            return Keccak256.hash(joined)
        }
        if (type in types) return hashStruct(type, value.jsonObject, types)
        val primitive = value.jsonPrimitive
        return when {
            type == "address" -> word(BigInteger(1, Hex.decode(primitive.contentOrNull ?: "")))
            type == "bool" -> word(if (primitive.booleanOrNull == true) BigInteger.ONE else BigInteger.ZERO)
            type == "string" -> Keccak256.hash(primitive.contentOrNull.orEmpty().toByteArray(Charsets.UTF_8))
            type == "bytes" -> Keccak256.hash(Hex.decode(primitive.contentOrNull.orEmpty()))
            type.startsWith("bytes") -> {
                val size = type.drop(5).toInt()
                val raw = Hex.decode(primitive.contentOrNull.orEmpty())
                require(raw.size == size) { "$type value has ${raw.size} bytes" }
                raw.copyOf(32)
            }
            type.startsWith("uint") || type.startsWith("int") -> word(parseInteger(primitive).mod(BigInteger.ONE.shiftLeft(256)))
            else -> throw IllegalArgumentException("Unsupported EIP-712 type $type")
        }
    }

    private fun word(value: BigInteger): ByteArray = Secp256k1.toBytes32(value)

    private fun parseInteger(primitive: JsonPrimitive): BigInteger {
        val text = primitive.contentOrNull ?: primitive.toString()
        return if (text.startsWith("0x") || text.startsWith("0X")) {
            BigInteger(text.drop(2), 16)
        } else {
            BigInteger(text)
        }
    }

    private fun primitiveText(element: JsonElement): String =
        element.jsonPrimitive.contentOrNull ?: element.toString()
}
