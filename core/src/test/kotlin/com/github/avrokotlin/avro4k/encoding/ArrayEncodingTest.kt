@file:OptIn(kotlin.time.ExperimentalTime::class)

package com.github.avrokotlin.avro4k.encoding

import com.github.avrokotlin.avro4k.Avro
import com.github.avrokotlin.avro4k.AvroAssertions
import com.github.avrokotlin.avro4k.decodeFromByteArray
import com.github.avrokotlin.avro4k.encodeRaw
import com.github.avrokotlin.avro4k.encodeToByteArray
import com.github.avrokotlin.avro4k.record
import com.github.avrokotlin.avro4k.schema
import com.github.avrokotlin.avro4k.writeIntBlocks
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.Serializable
import org.apache.avro.LogicalTypes
import org.apache.avro.Schema
import org.apache.avro.SchemaBuilder
import kotlin.time.Instant

internal class ArrayEncodingTest : StringSpec({
    "support array of booleans" {
        @Serializable
        data class TestArrayBooleans(val booleans: List<Boolean>)

        AvroAssertions.assertThat(TestArrayBooleans(listOf(true, false, true)))
            .isEncodedAs(record(listOf(true, false, true)))
    }
    "support array of nullable booleans" {
        @Serializable
        data class TestArrayBooleans(val booleans: List<Boolean?>)

        AvroAssertions.assertThat(TestArrayBooleans(listOf(true, null, false)))
            .isEncodedAs(record(listOf(true, null, false)))
    }
    "support List of doubles" {
        AvroAssertions.assertThat(TestListDoubles(listOf(12.54, 23.5, 9123.2314)))
            .isEncodedAs(record(listOf(12.54, 23.5, 9123.2314)))
    }
    "support List of records" {
        @Serializable
        data class TestListRecords(val records: List<Record>)

        AvroAssertions.assertThat(
            TestListRecords(
                listOf(
                    Record("qwe", 123.4),
                    Record("wer", 8234.324)
                )
            )
        ).isEncodedAs(
            record(
                listOf(
                    record("qwe", 123.4),
                    record("wer", 8234.324)
                )
            )
        )
    }
    "support List of nullable records" {
        @Serializable
        data class TestListNullableRecords(val records: List<Record?>)

        AvroAssertions.assertThat(
            TestListNullableRecords(
                listOf(
                    Record("qwe", 123.4),
                    null,
                    Record("wer", 8234.324)
                )
            )
        ).isEncodedAs(
            record(
                listOf(
                    record("qwe", 123.4),
                    null,
                    record("wer", 8234.324)
                )
            )
        )
    }
    "support Set of records" {
        AvroAssertions.assertThat(
            TestSetRecords(
                setOf(
                    Record("qwe", 123.4),
                    Record("wer", 8234.324)
                )
            )
        ).isEncodedAs(
            record(
                listOf(
                    record("qwe", 123.4),
                    record("wer", 8234.324)
                )
            )
        )
    }

    "support Set of strings" {
        AvroAssertions.assertThat(TestSetString(setOf("Qwe", "324", "q")))
            .isEncodedAs(record(listOf("Qwe", "324", "q")))
    }

    "decode arrays written in several blocks" {
        @Serializable
        data class TestTwoIntArrays(val first: List<Int>, val second: List<Int>)

        val bytes =
            encodeRaw {
                writeIntBlocks(listOf(1, 2), listOf(10, 11, 12))
                writeIntBlocks(listOf(7))
            }

        Avro.decodeFromByteArray<TestTwoIntArrays>(Avro.schema<TestTwoIntArrays>(), bytes) shouldBe TestTwoIntArrays(listOf(1, 2, 10, 11, 12), listOf(7))
    }
    "decode nested arrays written in several blocks" {
        val bytes =
            encodeRaw {
                writeLong(1)
                writeIntBlocks(listOf(1, 2), listOf(3))
                writeLong(2)
                writeIntBlocks()
                writeIntBlocks(listOf(4), listOf(5, 6))
                writeLong(0)
            }

        Avro.decodeFromByteArray<List<List<Int>>>(Avro.schema<List<List<Int>>>(), bytes) shouldBe listOf(listOf(1, 2, 3), emptyList(), listOf(4, 5, 6))
    }

    "decode arrays of ints around an array of unions" {
        @Serializable
        data class TestIntArraysAroundUnions(val first: List<Int>, val unions: List<Int>, val last: List<Int>)

        val ints = Schema.createArray(Schema.create(Schema.Type.INT))
        val unions = Schema.createArray(Schema.createUnion(Schema.create(Schema.Type.INT), Schema.create(Schema.Type.STRING)))
        val schema =
            SchemaBuilder.record("TestIntArraysAroundUnions").fields()
                .name("first").type(ints).noDefault()
                .name("unions").type(unions).noDefault()
                .name("last").type(ints).noDefault()
                .endRecord()
        val bytes =
            encodeRaw {
                writeIntBlocks(listOf(1, 2))
                writeLong(2)
                writeIndex(1)
                writeString("7")
                writeIndex(0)
                writeInt(8)
                writeLong(0)
                writeIntBlocks(listOf(3))
            }

        Avro.decodeFromByteArray<TestIntArraysAroundUnions>(schema, bytes) shouldBe TestIntArraysAroundUnions(listOf(1, 2), listOf(7, 8), listOf(3))
    }
    "decode an array of logical type elements" {
        val schema = Schema.createArray(LogicalTypes.timestampMillis().addToSchema(Schema.create(Schema.Type.LONG)))
        val bytes =
            encodeRaw {
                writeLong(2)
                writeLong(1_000)
                writeLong(2_000)
                writeLong(0)
            }

        Avro.decodeFromByteArray<List<Instant>>(schema, bytes) shouldBe listOf(Instant.fromEpochMilliseconds(1_000), Instant.fromEpochMilliseconds(2_000))
    }
    "decode consecutive arrays of different element types" {
        val writerSchema = Avro.schema<TestWriterArrays>()
        val bytes = Avro.encodeToByteArray(writerSchema, TestWriterArrays(listOf(1, 2), listOf("a", "b"), listOf(3, 4), listOf(listOf(5), listOf(6, 7))))

        Avro.decodeFromByteArray<TestReaderArrays>(writerSchema, bytes) shouldBe
            TestReaderArrays(listOf(1, 2), listOf("a", "b"), listOf(3L, 4L), listOf(listOf(5), listOf(6, 7)))
    }
}) {
    @Serializable
    private data class TestListDoubles(val doubles: List<Double>)

    @Serializable
    private data class TestSetString(val strings: Set<String>)

    @Serializable
    private data class TestSetRecords(val records: Set<Record>)

    @Serializable
    private data class Record(val str: String, val double: Double)

    @Serializable
    private data class TestWriterArrays(val ints: List<Int>, val strings: List<String>, val promotedToLongs: List<Int>, val nested: List<List<Int>>)

    @Serializable
    private data class TestReaderArrays(val ints: List<Int>, val strings: List<String>, val promotedToLongs: List<Long>, val nested: List<List<Int>>)
}