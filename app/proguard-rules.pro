# As bibliotecas usadas (Compose, Media3) já trazem as próprias regras, menos estas duas.

# youtubedl-android: o commons-compress cria por reflexão as classes que leem o zip do Python
-keep class org.apache.commons.compress.archivers.zip.** { *; }
# Jackson: a biblioteca o cria ao iniciar, e ele depende de reflexão
-keep class com.yausername.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-dontwarn java.beans.**
-dontwarn org.w3c.dom.bootstrap.**
