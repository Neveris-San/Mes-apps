package app.matournee;

import android.nfc.cardemulation.HostApduService;
import android.os.Bundle;

/** Émule une puce NFC Forum Type 4 (lecture seule) contenant un message NDEF. */
public class TagEmulatorService extends HostApduService {
    static volatile byte[] ndefFile = null;   // NLEN(2) + message ; null = inactif
    static volatile boolean active = false;
    private static final byte[] OK = {(byte) 0x90, 0x00};
    private static final byte[] NOT_FOUND = {0x6A, (byte) 0x82};
    private static final byte[] BAD_OFFSET = {0x6B, 0x00};
    private static final byte[] BAD_INS = {0x6D, 0x00};
    private int selected = 0; // 0 aucun, 1 CC, 2 NDEF

    static void set(byte[] message) {
        if (message == null) { ndefFile = null; active = false; return; }
        byte[] f = new byte[message.length + 2];
        f[0] = (byte) (message.length >> 8); f[1] = (byte) message.length;
        System.arraycopy(message, 0, f, 2, message.length);
        ndefFile = f; active = true;
    }

    private byte[] cc() {
        int max = Math.max(ndefFile.length, 0xFF);
        return new byte[]{0x00, 0x0F, 0x20, 0x00, (byte) 0xFF, 0x00, (byte) 0xFF,
                0x04, 0x06, (byte) 0xE1, 0x04, (byte) (max >> 8), (byte) max, 0x00, (byte) 0xFF};
    }

    private static byte[] cat(byte[] a, byte[] b) {
        byte[] r = new byte[a.length + b.length];
        System.arraycopy(a, 0, r, 0, a.length); System.arraycopy(b, 0, r, a.length, b.length); return r;
    }

    @Override
    public byte[] processCommandApdu(byte[] c, Bundle extras) {
        if (!active || ndefFile == null || c == null || c.length < 4) return NOT_FOUND;
        int ins = c[1] & 0xFF;
        if (ins == 0xA4) { // SELECT
            int p1 = c[2] & 0xFF;
            int lc = c.length > 4 ? c[4] & 0xFF : 0;
            if (p1 == 0x04) { selected = 0; return OK; } // SELECT AID
            if (lc == 2 && c.length >= 7) {
                int id = ((c[5] & 0xFF) << 8) | (c[6] & 0xFF);
                if (id == 0xE103) { selected = 1; return OK; }
                if (id == 0xE104) { selected = 2; return OK; }
            }
            return NOT_FOUND;
        }
        if (ins == 0xB0) { // READ BINARY
            int off = ((c[2] & 0xFF) << 8) | (c[3] & 0xFF);
            int le = c.length > 4 ? (c[4] & 0xFF) : 256; if (le == 0) le = 256;
            byte[] file = selected == 1 ? cc() : selected == 2 ? ndefFile : null;
            if (file == null || off > file.length) return BAD_OFFSET;
            int n = Math.min(le, file.length - off);
            byte[] out = new byte[n]; System.arraycopy(file, off, out, 0, n);
            return cat(out, OK);
        }
        return BAD_INS;
    }

    @Override public void onDeactivated(int reason) { selected = 0; }
}
