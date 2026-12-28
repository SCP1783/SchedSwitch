package com.schedswitch.app;

import android.os.Binder;
import android.os.Parcel;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;

/** Shizuku UserService: runs shell commands as ADB shell (UID 2000) only when root is absent. */
public class PrivilegedService extends Binder {
    public PrivilegedService() {}

    @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws android.os.RemoteException {
        if (code == 16777115) { System.exit(0); return true; }
        if (code == 1) {
            data.enforceInterface("com.schedswitch.app.IPrivilegedService");
            String cmd = data.readString();
            String[] res = exec(cmd);
            reply.writeString(res[0]);
            reply.writeString(res[1]);
            reply.writeInt(Integer.parseInt(res[2]));
            return true;
        }
        if (code == 2) {
            data.enforceInterface("com.schedswitch.app.IPrivilegedService");
            String path = data.readString();
            String body = data.readString();
            boolean ok = writeFile(path, body);
            reply.writeInt(ok ? 0 : 1);
            return true;
        }
        return super.onTransact(code, data, reply, flags);
    }

    private static boolean writeFile(String path, String body) {
        try {
            File f = new File(path);
            File dir = f.getParentFile();
            if (dir != null && !dir.exists()) dir.mkdirs();
            Writer w = new OutputStreamWriter(new FileOutputStream(f, false), "UTF-8");
            w.write(body);
            w.close();
            f.setExecutable(true, false);
            f.setReadable(true, false);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static String[] exec(String cmd) {
        StringBuilder sb = new StringBuilder();
        int rc = -1;
        try {
            Process p = new ProcessBuilder("sh", "-c", cmd).redirectErrorStream(true).start();
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
            r.close();
            rc = p.waitFor();
        } catch (Throwable t) {
            sb.append(t);
        }
        return new String[]{sb.toString().trim(), "", String.valueOf(rc)};
    }
}
