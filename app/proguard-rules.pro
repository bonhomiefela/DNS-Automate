# Keep Room entities & kotlinx serialization models
-keep class dev.bonhomiefela.dnsautomate.data.repository.BackupPayload { *; }
-keep class dev.bonhomiefela.dnsautomate.data.repository.BackupPayload$* { *; }
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# Keep Shizuku UserService binder
-keep class dev.bonhomiefela.dnsautomate.engine.shizuku.ShizukuShellService { *; }
-keep class dev.bonhomiefela.dnsautomate.IShizukuShellService { *; }
-keep class dev.bonhomiefela.dnsautomate.IShizukuShellService$* { *; }
