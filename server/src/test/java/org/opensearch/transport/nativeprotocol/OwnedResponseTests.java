/*
 * SPDX-License-Identifier: Apache-2.0
 *
 * The OpenSearch Contributors require contributions made to
 * this file be licensed under the Apache-2.0 license or a
 * compatible open source license.
 */

package org.opensearch.transport.nativeprotocol;

import org.apache.lucene.util.BytesRef;
import org.opensearch.Version;
import org.opensearch.common.io.stream.BytesStreamOutput;
import org.opensearch.common.settings.Settings;
import org.opensearch.common.util.concurrent.ThreadContext;
import org.opensearch.core.common.bytes.BytesArray;
import org.opensearch.core.common.bytes.BytesReference;
import org.opensearch.test.OpenSearchTestCase;

import java.io.IOException;
import java.util.Set;

public class OwnedResponseTests extends OpenSearchTestCase {
    public void testWireParityAndComponentLimit() throws IOException {
        for (int count : new int[] { 1, 10, 100, 257 }) {
            byte[][] fields = new byte[count][];
            for (int i = 0; i < count; i++) {
                fields[i] = new byte[4096 + i];
                fields[i][0] = (byte) i;
            }
            BytesReference expected = encode(fields, false, false);
            BytesReference actual = encode(fields, true, false);
            assertEquals(expected, actual);
            assertEquals(Math.min(count, 256), shared(actual, fields));
        }
    }

    public void testCompressionAndSmallFieldsStayInline() throws IOException {
        byte[][] fields = { new byte[0], new byte[4095], new byte[65536] };
        for (boolean compress : new boolean[] { false, true }) {
            BytesReference expected = encode(fields, false, compress);
            BytesReference actual = encode(fields, true, compress);
            assertEquals(expected, actual);
            assertEquals(compress ? 0 : 1, shared(actual, fields));
            assertEquals(0, shared(expected, fields));
        }
    }

    private static int shared(BytesReference bytes, byte[][] fields) throws IOException {
        int count = 0;
        var iterator = bytes.iterator();
        for (BytesRef ref = iterator.next(); ref != null; ref = iterator.next()) {
            for (byte[] field : fields) {
                if (ref.bytes == field) {
                    count++;
                }
            }
        }
        return count;
    }

    private static BytesReference encode(byte[][] fields, boolean owned, boolean compress) throws IOException {
        NativeOutboundMessage.Response response = new NativeOutboundMessage.Response(
            new ThreadContext(Settings.EMPTY),
            Set.of(),
            out -> {
                out.writeBytesReference(null);
                for (byte[] field : fields) {
                    out.writeBytesReference(owned ? BytesArray.takeOwnership(field) : new BytesArray(field));
                    out.writeInt(field.length);
                }
                out.writeBytesReference(new BytesArray(new byte[32768]));
            },
            Version.CURRENT,
            42L,
            false,
            compress
        );
        return response.serialize(new BytesStreamOutput());
    }
}
