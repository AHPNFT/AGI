import os
import glob
import re

path = 'e:/AGI/agi-desktop/src/main/kotlin/ai/agi/desktop/agent'
files = glob.glob(os.path.join(path, '**', '*.kt'), recursive=True)

for f in files:
    with open(f, 'r', encoding='utf-8') as fh:
        content = fh.read()
    
    # Count double-double quotes that aren't triple quotes
    # Pattern: "" not preceded or followed by another "
    count = len(re.findall(r'(?<!")""(?!")', content))
    if count > 5:
        print(f'{os.path.basename(f)}: {count} occurrences')
