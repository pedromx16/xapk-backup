# XAPK Backup (v1)

Gera um backup .xapk de um app instalado: APK base + splits + OBB + Android/data.
Saída: você escolhe a pasta e o nome do arquivo (seletor do Android).

## Compilar
1. Instale o Android Studio.
2. File > Open > selecione esta pasta e aguarde o Gradle sincronizar.
3. Build > Build APK(s) (ou Run, com o celular em modo depuração USB).

## Limites
- Dados privados (/data/data) não são copiados: exigem root.
- Acesso a Android/obb e Android/data de outros apps só funciona no Android 10 ou anterior
  (por isso targetSdk = 29 e requestLegacyExternalStorage = true).
- Para restaurar, instale o .xapk com um instalador de XAPK (ex.: SAI).
