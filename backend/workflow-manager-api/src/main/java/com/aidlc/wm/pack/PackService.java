package com.aidlc.wm.pack;

import com.aidlc.core.pack.Pack;
import com.aidlc.wm.config.AppPaths;
import org.springframework.stereotype.Service;

/** The loaded AIDLC pack; reloaded when the library is edited. */
@Service
public class PackService {

    private final AppPaths paths;
    private volatile Pack pack;

    public PackService(AppPaths paths) {
        this.paths = paths;
        this.pack = Pack.load(paths.packDir());
    }

    public Pack pack() {
        return pack;
    }

    public synchronized Pack reload() {
        pack = Pack.load(paths.packDir());
        return pack;
    }
}
