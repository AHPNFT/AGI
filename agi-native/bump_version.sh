#!/bin/bash

# 版本管理脚本
# 用法:
#   ./bump_version.sh patch    # 修订号 +1 (bug fixes)
#   ./bump_version.sh minor    # 次版本号 +1 (新功能)
#   ./bump_version.sh major    # 主版本号 +1 (重大更新)
#   ./bump_version.sh show     # 显示当前版本

PROPS_FILE="app/version.properties"

if [ ! -f "$PROPS_FILE" ]; then
    echo "Error: $PROPS_FILE not found"
    exit 1
fi

# 读取当前版本
MAJOR=$(grep "VERSION_MAJOR" $PROPS_FILE | cut -d'=' -f2)
MINOR=$(grep "VERSION_MINOR" $PROPS_FILE | cut -d'=' -f2)
PATCH=$(grep "VERSION_PATCH" $PROPS_FILE | cut -d'=' -f2)
CODE=$(grep "VERSION_CODE" $PROPS_FILE | cut -d'=' -f2)

echo "当前版本: $MAJOR.$MINOR.$PATCH ($CODE)"

case "$1" in
    patch)
        NEW_PATCH=$((PATCH + 1))
        NEW_CODE=$((CODE + 1))
        sed -i "s/VERSION_PATCH=.*/VERSION_PATCH=$NEW_PATCH/" $PROPS_FILE
        sed -i "s/VERSION_CODE=.*/VERSION_CODE=$NEW_CODE/" $PROPS_FILE
        echo "新版本: $MAJOR.$MINOR.$NEW_PATCH ($NEW_CODE)"
        ;;
    minor)
        NEW_MINOR=$((MINOR + 1))
        NEW_CODE=$((CODE + 1))
        sed -i "s/VERSION_MINOR=.*/VERSION_MINOR=$NEW_MINOR/" $PROPS_FILE
        sed -i "s/VERSION_PATCH=.*/VERSION_PATCH=0/" $PROPS_FILE
        sed -i "s/VERSION_CODE=.*/VERSION_CODE=$NEW_CODE/" $PROPS_FILE
        echo "新版本: $MAJOR.$NEW_MINOR.0 ($NEW_CODE)"
        ;;
    major)
        NEW_MAJOR=$((MAJOR + 1))
        NEW_CODE=$((CODE + 1))
        sed -i "s/VERSION_MAJOR=.*/VERSION_MAJOR=$NEW_MAJOR/" $PROPS_FILE
        sed -i "s/VERSION_MINOR=.*/VERSION_MINOR=0/" $PROPS_FILE
        sed -i "s/VERSION_PATCH=.*/VERSION_PATCH=0/" $PROPS_FILE
        sed -i "s/VERSION_CODE=.*/VERSION_CODE=$NEW_CODE/" $PROPS_FILE
        echo "新版本: $NEW_MAJOR.0.0 ($NEW_CODE)"
        ;;
    show)
        ;;
    *)
        echo "用法: $0 {patch|minor|major|show}"
        exit 1
        ;;
esac
