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
    content = re.sub(
        r'Regex\(""((?:[^"]|\\")*)""\)',
        r'Regex("""\1""")',
        content
    )
    
    # Fix appendLine("...") patterns with double-double quotes
    # Pattern: appendLine(""...""), but only where "" is used as string delimiter
    # This is tricky - we need to identify patterns like:
    # appendLine(""{  ...  }"") -> appendLine("""{  ...  }""")
    # But NOT break valid Kotlin: appendLine("text")
    
    # Fix specific patterns where "" is used as string delimiter in JSON building
    # Pattern: something(""..."" ) where the content has JSON-like structure
    content = re.sub(
        r'appendLine\(""((?:[^"]|\\")*)""\)',
        r'appendLine("""\1""")',
        content
    )
    
    # Fix append(""..."" ) patterns
    content = re.sub(
        r'append\(""((?:[^"]|\\")*)""\)',
        r'append("""\1""")',
        content
    )
    
    # Fix put(""..."" ) patterns  
    content = re.sub(
        r'put\(""((?:[^"]|\\")*)""\)',
        r'put("""\1""")',
        content
    )
    
    # Fix generic string patterns: = ""..."" at end of line or before )
    # Pattern: = ""something"" followed by ) or end
    content = re.sub(
        r'=\s*""([^"]*(?:\\"[^"]*)*)""\s*\)',
        r'="""\1""")',
        content
    )
    
    # Fix string concatenation with ""...""
    # Pattern: + ""..."" 
    content = re.sub(
        r'\+\s*""((?:[^"]|\\")*)""',
        r'+"""\1"""',
        content
    )
    
    if content != original:
        with open(f, 'w', encoding='utf-8') as fh:
            fh.write(content)
        fixed += 1
        print(f'Fixed: {os.path.basename(f)}')

print(f'Total fixed: {fixed} files')
