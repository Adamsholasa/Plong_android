package com.plong.engine.privilege.shizuku;

interface IPlongShizukuService {
    void destroy() = 16777114;
    int trimCaches(long targetBytes) = 1;
    int forceStop(String packageName) = 2;
}
