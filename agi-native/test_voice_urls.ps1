$urls = @(
    "https://modelscope.cn/api/v1/models/pengzhendong/sherpa-onnx-streaming-zipformer-bilingual-zh-en-2023-02-20/repo?Revision=master&FilePath=sherpa-onnx-streaming-zipformer-bilingual-zh-en-2023-02-20.tar.bz2",
    "https://modelscope.cn/api/v1/models/csukuangfj/sherpa-onnx-streaming-paraformer-bilingual-zh-en/repo?Revision=master&FilePath=sherpa-onnx-streaming-paraformer-bilingual-zh-en.tar.bz2",
    "https://hf-mirror.com/csukuangfj/sherpa-onnx-streaming-zipformer-bilingual-zh-en-2023-02-20/resolve/main/sherpa-onnx-streaming-zipformer-bilingual-zh-en-2023-02-20.tar.bz2",
    "https://huggingface.co/csukuangfj/sherpa-onnx-streaming-zipformer-bilingual-zh-en-2023-02-20/resolve/main/sherpa-onnx-streaming-zipformer-bilingual-zh-en-2023-02-20.tar.bz2",
    "https://gh-proxy.com/https://github.com/k2-fsa/sherpa-onnx/releases/download/stt-models/sherpa-onnx-streaming-zipformer-bilingual-zh-en-2023-02-20.tar.bz2",
    "https://ghgo.xyz/https://github.com/k2-fsa/sherpa-onnx/releases/download/stt-models/sherpa-onnx-streaming-zipformer-bilingual-zh-en-2023-02-20.tar.bz2",
    "https://ghps.cc/https://github.com/k2-fsa/sherpa-onnx/releases/download/stt-models/sherpa-onnx-streaming-zipformer-bilingual-zh-en-2023-02-20.tar.bz2",
    "https://github.com/k2-fsa/sherpa-onnx/releases/download/stt-models/sherpa-onnx-streaming-zipformer-bilingual-zh-en-2023-02-20.tar.bz2"
)

Write-Host "=== STT 模型下载链接测试 ===" -ForegroundColor Cyan
Write-Host "模型: sherpa-onnx-streaming-zipformer-bilingual-zh-en-2023-02-20"
Write-Host ""

foreach ($url in $urls) {
    $shortUrl = if ($url.Length -gt 80) { $url.Substring(0, 77) + "..." } else { $url }
    try {
        $r = Invoke-WebRequest -Uri $url -Method Head -TimeoutSec 15 -UseBasicParsing
        $status = $r.StatusCode
        if ($status -eq 200) {
            Write-Host "[OK] $status - $shortUrl" -ForegroundColor Green
        } else {
            Write-Host "[WARN] $status - $shortUrl" -ForegroundColor Yellow
        }
    } catch {
        $msg = $_.Exception.Message
        if ($msg.Length -gt 60) { $msg = $msg.Substring(0, 57) + "..." }
        Write-Host "[FAIL] - $shortUrl ($msg)" -ForegroundColor Red
    }
}
