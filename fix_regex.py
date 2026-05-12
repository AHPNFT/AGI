import os
import glob
import re

path = 'e:/AGI/agi-desktop/src/main/kotlin/ai/agi/desktop/agent'
files = glob.glob(os.path.join(path, '**', '*.kt'), recursive=True)
fixed = 0

for f in files:
    with open(f, 'r', encoding='utf-8') as fh:
        content = fh.read()
    
    original = content
    
    # Fix Regex(""..."") -> Regex("""...""")
    # Pattern: Regex("" followed by content ending with "") 
    # This replaces double-quote string delimiters with triple-quote
    content = re.sub(
        r'Regex\(""((?:[^"]|\\")*)""\)',
        r'Regex("""\1""")',
        content
    )
    
    # Also fix cases like buildString { appendLine("...") } with double-double quotes
    # Fix string literals that use "" instead of " for simple strings
    # But we need to be careful not to break valid Kotlin code
    
    if content != original:
        with open(f, 'w', encoding='utf-8') as fh:
            fh.write(content)
        fixed += 1
        print(f'Fixed: {os.path.basename(f)}')

print(f'Total fixed: {fixed} files')
