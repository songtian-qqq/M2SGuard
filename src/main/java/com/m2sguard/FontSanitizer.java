package com.m2sguard;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class FontSanitizer {

    private static final int SFNT_TRUETYPE = 0x00010000;
    private static final int SFNT_APPLE = 0x74727565;
    private static final int SFNT_CFF = 0x4F54544F;
    private static final int TTC_TAG = 0x74746366;

    private static final int HEAD_TAG = 0x68656164;
    private static final int MAXP_TAG = 0x6D617870;
    private static final int LOCA_TAG = 0x6C6F6361;
    private static final int GLYF_TAG = 0x676C7966;
    private static final int FPGM_TAG = 0x6670676D;
    private static final int PREP_TAG = 0x70726570;
    private static final int DEAD_TAG = 0x7A7A7A7A;

    private FontSanitizer() {
    }

    public static Result sanitize(ByteBuffer buffer) {
        if (buffer == null) {
            return Result.NONE;
        }
        try {
            ByteBuffer data = buffer.duplicate().order(ByteOrder.BIG_ENDIAN);
            int start = 0;
            int end = Math.max(data.position(), data.limit());
            if (end < 12) {
                return Result.NONE;
            }
            int version = data.getInt(start);
            Stats stats = new Stats();
            if (version == TTC_TAG) {
                int count = data.getInt(start + 8);
                if (count <= 0 || count > 512) {
                    return Result.NONE;
                }
                for (int i = 0; i < count; i++) {
                    int record = start + 12 + i * 4;
                    if (record + 4 > end) {
                        break;
                    }
                    long face = start + Integer.toUnsignedLong(data.getInt(record));
                    if (face + 12 <= end) {
                        sanitizeFace(data, start, (int) face, end, stats);
                    }
                }
            } else if (version == SFNT_TRUETYPE || version == SFNT_APPLE || version == SFNT_CFF) {
                sanitizeFace(data, start, start, end, stats);
            } else {
                return Result.NONE;
            }
            return stats.toResult();
        } catch (RuntimeException ignored) {
            return Result.NONE;
        }
    }

    private static void sanitizeFace(ByteBuffer data, int origin, int face, int end, Stats stats) {
        if (face + 12 > end) {
            return;
        }
        int tableCount = data.getShort(face + 4) & 0xFFFF;
        if (tableCount <= 0 || tableCount > 4096) {
            return;
        }
        if ((long) face + 12L + (long) tableCount * 16L > end) {
            return;
        }

        int head = -1;
        int maxp = -1;
        int loca = -1;
        int glyf = -1;
        int locaLength = 0;
        int glyfLength = 0;
        boolean fontTable = false;

        for (int i = 0; i < tableCount; i++) {
            int record = face + 12 + i * 16;
            int tag = data.getInt(record);
            long offset = Integer.toUnsignedLong(data.getInt(record + 8));
            long length = Integer.toUnsignedLong(data.getInt(record + 12));
            long absolute = (long) origin + offset;
            if (absolute + length > end) {
                continue;
            }
            if (tag == FPGM_TAG || tag == PREP_TAG) {
                data.putInt(record, DEAD_TAG);
                stats.tables++;
                continue;
            }
            if (tag == HEAD_TAG) {
                head = (int) absolute;
                fontTable = true;
            } else if (tag == MAXP_TAG) {
                maxp = (int) absolute;
                fontTable = true;
            } else if (tag == LOCA_TAG) {
                loca = (int) absolute;
                locaLength = (int) length;
                fontTable = true;
            } else if (tag == GLYF_TAG) {
                glyf = (int) absolute;
                glyfLength = (int) length;
                fontTable = true;
            }
        }

        if (!fontTable) {
            return;
        }
        stats.faces++;

        if (head < 0 || maxp < 0 || loca < 0 || glyf < 0) {
            return;
        }
        if (head + 52 > end || maxp + 6 > end) {
            return;
        }

        boolean longLoca = data.getShort(head + 50) != 0;
        int glyphCount = data.getShort(maxp + 4) & 0xFFFF;
        long locaNeeded = longLoca ? (long) (glyphCount + 1) * 4L : (long) (glyphCount + 1) * 2L;
        if (locaNeeded > locaLength) {
            return;
        }

        int previous = readLoca(data, loca, 0, longLoca);
        if (previous != 0) {
            return;
        }
        for (int i = 0; i < glyphCount; i++) {
            int from = previous;
            int to = readLoca(data, loca, i + 1, longLoca);
            previous = to;
            if (from < 0 || to <= from || to > glyfLength) {
                continue;
            }
            int glyphStart = glyf + from;
            int glyphEnd = glyf + to;
            if (glyphStart + 10 > glyphEnd) {
                continue;
            }
            int contours = data.getShort(glyphStart);
            if (contours >= 0) {
                long lengthPosition = (long) glyphStart + 10L + (long) contours * 2L;
                if (lengthPosition + 2L <= glyphEnd && stripInstructions(data, (int) lengthPosition, glyphEnd)) {
                    stats.glyphs++;
                }
            } else if (contours == -1) {
                int cursor = glyphStart + 10;
                int flags = 0;
                while (true) {
                    if (cursor + 4 > glyphEnd) {
                        cursor = -1;
                        break;
                    }
                    flags = data.getShort(cursor) & 0xFFFF;
                    cursor += 4;
                    cursor += (flags & 0x0001) != 0 ? 4 : 2;
                    if ((flags & 0x0008) != 0) {
                        cursor += 2;
                    } else if ((flags & 0x0040) != 0) {
                        cursor += 4;
                    } else if ((flags & 0x0080) != 0) {
                        cursor += 8;
                    }
                    if ((flags & 0x0020) == 0) {
                        break;
                    }
                }
                if (cursor >= 0 && (flags & 0x0100) != 0 && cursor + 2 <= glyphEnd
                        && stripInstructions(data, cursor, glyphEnd)) {
                    stats.glyphs++;
                }
            }
        }
    }

    private static boolean stripInstructions(ByteBuffer data, int lengthPosition, int glyphEnd) {
        int length = data.getShort(lengthPosition) & 0xFFFF;
        if (length <= 0) {
            return false;
        }
        long instructionStart = (long) lengthPosition + 2L;
        long instructionEnd = instructionStart + length;
        if (instructionEnd > glyphEnd) {
            return false;
        }
        boolean changed = false;
        for (int position = (int) instructionStart; position < (int) instructionEnd; position++) {
            if (data.get(position) != 0) {
                data.put(position, (byte) 0);
                changed = true;
            }
        }
        return changed;
    }

    private static int readLoca(ByteBuffer data, int base, int index, boolean longFormat) {
        if (longFormat) {
            return data.getInt(base + index * 4);
        }
        return (data.getShort(base + index * 2) & 0xFFFF) * 2;
    }

    public static final class Result {

        public static final Result NONE = new Result(false, 0, 0, 0);

        private final boolean recognized;
        private final int faces;
        private final int tables;
        private final int glyphs;

        private Result(boolean recognized, int faces, int tables, int glyphs) {
            this.recognized = recognized;
            this.faces = faces;
            this.tables = tables;
            this.glyphs = glyphs;
        }

        public boolean isRecognized() {
            return recognized;
        }

        public boolean isModified() {
            return tables > 0 || glyphs > 0;
        }

        public int getFaces() {
            return faces;
        }

        public int getTables() {
            return tables;
        }

        public int getGlyphs() {
            return glyphs;
        }
    }

    private static final class Stats {

        private int faces;
        private int tables;
        private int glyphs;

        private Result toResult() {
            return new Result(faces > 0, faces, tables, glyphs);
        }
    }
}