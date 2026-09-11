package com.tiebalite.watch.proto

import java.io.ByteArrayOutputStream

internal data class ProtoTag(val field: Int, val wireType: Int)

internal class ProtoWriter {
    private val out = ByteArrayOutputStream()

    fun varint(value: Long) {
        var remaining = value
        do {
            var byte = (remaining and 0x7f).toInt()
            remaining = remaining ushr 7
            if (remaining != 0L) byte = byte or 0x80
            out.write(byte)
        } while (remaining != 0L)
    }

    fun tag(field: Int, wireType: Int) = varint((field * 8L) + wireType)
    fun int(field: Int, value: Long) { if (value != 0L) { tag(field, 0); varint(value) } }
    fun string(field: Int, value: String) {
        if (value.isEmpty()) return
        val bytes = value.toByteArray(Charsets.UTF_8)
        tag(field, 2); varint(bytes.size.toLong()); out.write(bytes)
    }
    fun message(field: Int, bytes: ByteArray) {
        tag(field, 2); varint(bytes.size.toLong()); out.write(bytes)
    }
    fun bytes(): ByteArray = out.toByteArray()
}

internal class ProtoReader(private val data: ByteArray) {
    private var position = 0
    fun isEnd(): Boolean = position >= data.size

    fun varint(): Long {
        var result = 0L
        var shift = 0
        repeat(10) {
            check(position < data.size) { "Truncated protobuf varint" }
            val byte = data[position++].toInt() and 0xff
            result = result or ((byte and 0x7f).toLong() shl shift)
            if (byte and 0x80 == 0) return result
            shift += 7
        }
        error("Invalid protobuf varint")
    }

    fun tag(): ProtoTag {
        val value = varint().toInt()
        return ProtoTag(value ushr 3, value and 7)
    }

    fun string(): String = messageBytes().toString(Charsets.UTF_8)
    fun message(): ProtoReader = ProtoReader(messageBytes())
    fun messageBytes(): ByteArray {
        val length = varint().toInt()
        require(length >= 0 && position + length <= data.size) { "Truncated protobuf message" }
        return data.copyOfRange(position, position + length).also { position += length }
    }

    fun skip(wireType: Int) {
        when (wireType) {
            0 -> varint()
            1 -> advance(8)
            2 -> advance(varint().toInt())
            5 -> advance(4)
            else -> error("Unsupported protobuf wire type $wireType")
        }
    }

    private fun advance(count: Int) {
        require(count >= 0 && position + count <= data.size) { "Truncated protobuf field" }
        position += count
    }
}
