import os
path = 'app/src/main/java/com/example/wear/WearSyncProtocol.kt'
with open(path, 'r', encoding='utf-8') as f:
    content = f.read()

content = content.replace('"WANTS"', 'WatchEntryBucket.WANTS.name')

with open(path, 'w', encoding='utf-8') as f:
    f.write(content)
