package dev.bonhomiefela.dnsautomate;

interface IShizukuShellService {
    void destroy() = 16777114;
    String grantWriteSecureSettings(String packageName) = 1;
    String runPrivateDnsCommand(String mode, String specifier) = 2;
}
