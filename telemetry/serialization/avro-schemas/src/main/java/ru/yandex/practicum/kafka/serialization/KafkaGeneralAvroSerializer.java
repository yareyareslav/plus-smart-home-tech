package ru.yandex.practicum.kafka.serialization;

import org.apache.avro.io.EncoderFactory;
import org.apache.avro.specific.SpecificDatumWriter;
import org.apache.avro.specific.SpecificRecordBase;
import org.apache.kafka.common.errors.SerializationException;
import org.apache.kafka.common.serialization.Serializer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

public class KafkaGeneralAvroSerializer implements Serializer<SpecificRecordBase> {
    @Override
    public byte[] serialize(String topic, SpecificRecordBase data) {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            if (data != null) {
                var encoder = EncoderFactory.get().binaryEncoder(output, null);
                new SpecificDatumWriter<SpecificRecordBase>(data.getSchema()).write(data, encoder);
                encoder.flush();
            }
            return output.toByteArray();
        } catch (IOException exception) {
            throw new SerializationException("Failed to serialize Avro record for " + topic, exception);
        }
    }
}
