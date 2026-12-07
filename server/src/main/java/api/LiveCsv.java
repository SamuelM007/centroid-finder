package api;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;

/**
 * Reads a job's CSV while the processor may still be writing it. The last row can be only partly
 * written, so both methods stop at the last line break.
 */
final class LiveCsv {
    // Enough of the end of the CSV to always include a whole row
    private static final int TAIL_BYTES = 256;

    private LiveCsv() {}

    /**
     * Reads the complete rows after a position in the file.
     *
     * @param csv  the CSV file
     * @param from how many bytes to skip: 0 for the whole file, or the total length of the rows already read
     * @return the rows, or an empty string if there are no new ones or the file doesn't exist yet
     */
    static String rowsFrom(File csv, long from) {
        try (RandomAccessFile file = new RandomAccessFile(csv, "r")) {
            long length = file.length();
            if (from >= length) {
                return "";
            }
            byte[] bytes = new byte[(int) (length - from)];
            file.seek(from);
            file.readFully(bytes);
            String text = new String(bytes, StandardCharsets.US_ASCII);
            return text.substring(0, text.lastIndexOf('\n') + 1);
        } catch (IOException e) {
            return "";
        }
    }

    /**
     * Reads the time of the last complete row.
     *
     * @return the time in seconds, or 0 if there's no complete row yet
     */
    static double lastSeconds(File csv) {
        String tail = rowsFrom(csv, Math.max(0, csv.length() - TAIL_BYTES)).stripTrailing();
        String row = tail.substring(tail.lastIndexOf('\n') + 1);
        try {
            return Double.parseDouble(row.split(",")[0]);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
