package com.swastik.force5g;

interface IShellService {
    void destroy() = 16777114; // Shizuku reserved transaction id
    String exec(String cmd) = 1;
}
