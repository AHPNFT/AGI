import os
import glob

path = 'e:/AGI/agi-desktop/src/main/kotlin/ai/agi/desktop/agent'
files = glob.glob(os.path.join(path, '**', '*.kt'), recursive=True)
fixed = 0
for f in files:
    with open(f, 'r', encoding='utf-8') as fh:
        c = fh.read()
    n = c.replace('\u201c', '"').replace('\u201d', '"')
    if c != n:
        with open(f, 'w', encoding='utf-8') as fh:
            fh.write(n)
        fixed += 1
        print(f'Fixed: {os.path.basename(f)}')
print(f'Total fixed: {fixed} files')
