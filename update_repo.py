import os
path = 'app/src/main/java/com/example/data/LocalJsonRepository.kt'
with open(path, 'r', encoding='utf-8') as f:
    content = f.read()

content = content.replace('"wantsKeepPercent"', 'LegacyWireNames.WANTS_KEEP_PERCENT')
content = content.replace('"cat_needs"', 'LegacyWireNames.CAT_NEEDS')
content = content.replace('"cat_wants"', 'LegacyWireNames.CAT_WANTS')

with open(path, 'w', encoding='utf-8') as f:
    f.write(content)
