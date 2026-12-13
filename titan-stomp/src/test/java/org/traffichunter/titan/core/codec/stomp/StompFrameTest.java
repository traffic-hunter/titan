package org.traffichunter.titan.core.codec.stomp;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayNameGeneration;
import org.junit.jupiter.api.DisplayNameGenerator.ReplaceUnderscores;
import org.junit.jupiter.api.Test;
import org.traffichunter.titan.core.codec.stomp.StompHeaders.Elements;
import org.traffichunter.titan.core.message.DispatchResult;
import org.traffichunter.titan.core.util.buffer.Buffer;

/**
 * @author yungwang-o
 */
@DisplayNameGeneration(ReplaceUnderscores.class)
class StompFrameTest {

    @Test
    void generate_stomp_frame_test() {
        StompFrame stompFrame = getStompFrame();

        String stompMessage = stompFrame.toString();

        System.out.println(stompMessage);
    }

    @Test
    void parse_stomp_message_test() {
        StompFrame stompFrame = getStompFrame();

        String stompMessage = stompFrame.toString();

        StompFrame parseFrame = StompFrame.doParse(stompMessage, StompHeaders.create());

        Assertions.assertEquals(parseFrame.getCommand(), stompFrame.getCommand());

        StompHeaders headers = stompFrame.getHeaders();
        headers.keySet().forEach(key ->
                Assertions.assertEquals(stompFrame.getHeaders().get(key), parseFrame.getHeaders().get(key))
        );
        Assertions.assertArrayEquals(parseFrame.body(), stompFrame.body());
    }

    @Test
    void consume_buffer_and_keep_copied_body() {
        Buffer body = Buffer.heap().alloc("body");

        StompFrame frame = StompFrame.create(
                StompHeaders.create(),
                StompCommand.SEND,
                body
        );

        assertEquals(0, body.byteBuf().refCnt());
        assertArrayEquals("body".getBytes(StandardCharsets.UTF_8), frame.body());
    }

    private static StompFrame getStompFrame() {
        StompHeaders headers = new StompHeaders(new HashMap<>(), "titan", "v1.1.0");
        headers.put(Elements.HOST, "localhost:8080");
        headers.put(Elements.DESTINATION, "test_destination");

        String body = "hihi";
        return StompFrame.create(headers, StompCommand.SEND, body.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void do_parse_reads_back_an_escaped_header_value() {
        StompHeaders headers = StompHeaders.create();
        headers.put(Elements.DESTINATION, "/topic/price");
        headers.put(Elements.RECEIPT, "run-7:producer-2");
        StompFrame frame = StompFrame.create(headers, StompCommand.SEND, "hi".getBytes(StandardCharsets.UTF_8));

        // The WebSocket path parses the bytes the frame was written as, which are escaped.
        Buffer written = frame.toBuffer();
        StompFrame parsed = StompFrame.doParse(written.toString(), StompHeaders.create());
        written.release();

        assertEquals("run-7:producer-2", parsed.getHeader(Elements.RECEIPT));
        assertEquals("/topic/price", parsed.getHeader(Elements.DESTINATION));
    }

    @Test
    void to_buffer_writes_the_wire_format() {
        StompHeaders headers = StompHeaders.create();
        headers.put(Elements.RECEIPT, "가:나");
        byte[] body = "x".repeat(2048).getBytes(StandardCharsets.UTF_8);
        StompFrame frame = StompFrame.create(headers, StompCommand.SEND, body);

        Buffer buffer = frame.toBuffer();
        try {
            assertEquals("SEND\r\nreceipt:가\\c나\r\n\r\n" + "x".repeat(2048) + "\u0000", buffer.toString());
        } finally {
            buffer.release();
        }
    }

    @Test
    void do_parse_rejects_a_header_line_without_a_colon() {
        StompFrame parsed = StompFrame.doParse("SEND\r\nbroken\r\n\r\nhi\u0000", StompHeaders.create());

        assertSame(StompFrame.ERR_STOMP_FRAME, parsed);
    }

    @Test
    void do_parse_accepts_group_header() {
        StompHeaders headers = StompHeaders.create();
        headers.put(Elements.DESTINATION, "/topic/price");
        headers.put(Elements.GROUP, "market");
        StompFrame frame = StompFrame.create(headers, StompCommand.SEND, "hi".getBytes(StandardCharsets.UTF_8));

        StompFrame parsed = StompFrame.doParse(frame.toString(), StompHeaders.create());

        assertEquals("market", parsed.getHeader(Elements.GROUP));
    }

    @Test
    void error_frame_content_length_counts_utf8_bytes() {
        StompFrame frame = StompFrame.errorFrame("Failed to send.", "destination = /topic/주문");

        assertEquals(
                String.valueOf("destination = /topic/주문".getBytes(StandardCharsets.UTF_8).length),
                frame.getHeader(Elements.CONTENT_LENGTH)
        );
    }

    @Test
    void error_code_frame_carries_code_message_and_detail() {
        StompFrame frame = StompErrorCode.TOO_MANY_SUBSCRIPTIONS.frame("A client can hold at most 1 subscriptions");

        assertEquals(StompCommand.ERROR, frame.getCommand());
        assertEquals("3001 Too many subscriptions", frame.getHeader(Elements.MESSAGE));
        assertEquals("A client can hold at most 1 subscriptions", new String(frame.body(), StandardCharsets.UTF_8));
    }

    @Test
    void error_code_is_read_from_the_start_of_the_message_header() {
        assertEquals(3001, StompErrorCode.parse("3001 Too many subscriptions"));
        assertEquals(1000, StompErrorCode.parse("1000"));
        assertEquals(-1, StompErrorCode.parse("Too many subscriptions"));
        assertEquals(-1, StompErrorCode.parse(null));
    }

    @Test
    void error_codes_are_unique_and_queue_refusals_match_dispatch_results() {
        Set<Integer> codes = new HashSet<>();
        for (StompErrorCode code : StompErrorCode.values()) {
            assertTrue(codes.add(code.code()), "duplicate code " + code.code());
        }
        for (DispatchResult result : DispatchResult.values()) {
            if (result != DispatchResult.ACCEPTED) {
                assertEquals(result.code(), StompErrorCode.of(result).code());
            }
        }
    }
}
