#!/data/data/com.termux/files/usr/bin/bash
# ==============================================================================
#  🌐 Termux Browser - Automated Full Diagnostic & Feature Test Script
# ==============================================================================

PORT=${TBROWSER_PORT:-8765}
HOST="${TBROWSER_HOST:-127.0.0.1}"
BASE="http://${HOST}:${PORT}"

GREEN='\033[0;32m'
RED='\033[0;31m'
YELLOW='\033[1;33m'
CYAN='\033[0;36m'
NC='\033[0m' # No Color

echo -e "${CYAN}======================================================${NC}"
echo -e "${CYAN}   🚀 Starting Termux Browser Full Automation Test     ${NC}"
echo -e "${CYAN}   Target Server: ${BASE}                             ${NC}"
echo -e "${CYAN}======================================================${NC}"
echo ""

PASSED=0
FAILED=0

run_test() {
    local test_name="$1"
    local command="$2"
    echo -e "${YELLOW}▶ Testing: ${test_name}...${NC}"
    
    result=$(eval "$command")
    local status=$?
    
    if [ $status -eq 0 ] && [ -n "$result" ]; then
        echo -e "${GREEN}  ✔ PASS:${NC} ${result:0:80}"
        PASSED=$((PASSED + 1))
    else
        echo -e "${RED}  ✘ FAIL${NC}"
        FAILED=$((FAILED + 1))
    fi
    echo ""
    sleep 1
}

# 1. Test Server Connectivity & Status
run_test "1. Server Status & Health Check" \
    "curl -s ${BASE}/status | grep '\"status\": \"ok\"'"

# 2. Test Open Google
run_test "2. Open Google Website" \
    "curl -s -X POST ${BASE}/open -H 'Content-Type: application/json' -d '{\"url\":\"https://www.google.com\"}' | grep '\"status\":\"ok\"'"

sleep 2

# 3. Test JavaScript Title Evaluation
run_test "3. JavaScript Execution (document.title)" \
    "curl -s -X POST ${BASE}/eval -H 'Content-Type: application/json' -d '{\"script\":\"document.title\"}'"

# 4. Test Typing into Input Field
run_test "4. Typing search query into input" \
    "curl -s -X POST ${BASE}/type -H 'Content-Type: application/json' -d '{\"selector\":\"input[name=q], textarea[name=q]\",\"text\":\"Termux Android Automation\"}'"

sleep 1

# 5. Test Scrolling
run_test "5. Scrolling Page" \
    "curl -s -X POST ${BASE}/scroll -H 'Content-Type: application/json' -d '{\"y\":400}'"

# 6. Test HTML Page Source Extraction (Scraping)
run_test "6. Page Source (HTML) Extraction" \
    "curl -s ${BASE}/source | head -c 120"

# 7. Test Plain Text Extraction
run_test "7. Plain Text Extraction" \
    "curl -s ${BASE}/text | head -c 120"

# 8. Test Screenshot Capture
run_test "8. Screenshot Capture (Saving test_screen.png)" \
    "curl -s ${BASE}/screenshot -o test_screen.png && [ -s test_screen.png ] && echo 'Screenshot saved ($(wc -c < test_screen.png) bytes)'"

# 9. Test New Tab Creation
run_test "9. Open New Tab (GitHub)" \
    "curl -s -X POST ${BASE}/tabs/new -H 'Content-Type: application/json' -d '{\"url\":\"https://github.com\"}'"

sleep 2

# 10. Test Tabs List
run_test "10. Get List of Open Tabs" \
    "curl -s ${BASE}/tabs | grep '\"tabs\"'"

# 11. Test Cookies Query
run_test "11. Get Cookies for Active Tab" \
    "curl -s ${BASE}/cookies"

# 12. Test Navigation (Back & Reload)
run_test "12. Page Reload" \
    "curl -s ${BASE}/reload | grep '\"status\":\"ok\"'"

# 13. Test Bug Hunting Commands API
run_test "13. Bug Hunting Commands (A-Z 68+)" \
    "curl -s ${BASE}/bughunt.json?target=example.com | grep '\"status\":\"ok\"'"

# 14. Test Website File Structure Tree API
run_test "14. Website File Structure Tree (tbrowser structure)" \
    "curl -s ${BASE}/structure.json | grep '\"status\":\"ok\"'"

echo -e "${CYAN}======================================================${NC}"
echo -e "${CYAN}                   TEST SUMMARY                        ${NC}"
echo -e "${CYAN}======================================================${NC}"
echo -e "Total Tests: $((PASSED + FAILED))"
echo -e "${GREEN}Passed: ${PASSED}${NC}"
if [ $FAILED -gt 0 ]; then
    echo -e "${RED}Failed: ${FAILED}${NC}"
else
    echo -e "${GREEN}All tests completed successfully! 🎉${NC}"
fi
echo -e "${CYAN}======================================================${NC}"
