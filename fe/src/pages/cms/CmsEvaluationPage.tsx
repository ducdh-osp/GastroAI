import { useAppFeedback } from '../../hooks/useAppFeedback'
import {
  AlertOutlined,
  CheckCircleOutlined,
  CloseCircleOutlined,
  DatabaseOutlined,
  DeleteOutlined,
  EditOutlined,
  ExperimentOutlined,
  InfoCircleOutlined,
  PlayCircleOutlined,
  PlusOutlined,
  ReloadOutlined,
  SafetyCertificateOutlined,
} from '@ant-design/icons'
import {
  Alert,
  Button,
  Card,
  Col,
  Empty,
  Input,
  Popconfirm,
  Progress,
  Radio,
  Row,
  Select,
  Space,
  Spin,
  Statistic,
  Table,
  Tabs,
  Tag,
  Tooltip,
  Typography,
} from 'antd'
import type { ColumnsType } from 'antd/es/table'
import { useEffect, useMemo, useState } from 'react'
import {
  deleteTriageCase,
  getEvaluationSummary,
  getRagEvaluation,
  getTriageEvaluation,
  runRagEvaluation,
  runTriageEvaluation,
  type CategoryMetric,
  type EvaluationSummary,
  type RagEvaluationReport,
  type RagQueryEvalResult,
  type RetrievedChunkSnippet,
  type TriageCaseEvalResult,
  type TriageEvaluationReport,
} from '../../api/cmsEvaluation'
import { AddTriageCasesModal, EditTriageCaseModal } from '../../components/cms/AddTriageCasesModal'
import { CmsAppShell } from '../../components/cms/CmsAppShell'
import { extractErrorMessage } from '../../lib/errors'

const { Title, Text, Paragraph } = Typography

function MetricInfoTip({ text }: { text: string }) {
  return (
    <Tooltip title={text} placement="top" styles={{ root: { maxWidth: 300 } }}>
      <InfoCircleOutlined
        className="ml-1.5 cursor-help text-xs text-slate-400 transition-colors hover:text-slate-600 dark:text-neutral-500 dark:hover:text-neutral-300"
        aria-label="Giải thích chỉ số"
      />
    </Tooltip>
  )
}

export default function CmsEvaluationPage() {
  const notification = useAppFeedback()
  const [activeTab, setActiveTab] = useState<'triage' | 'rag'>('triage')
  const [summary, setSummary] = useState<EvaluationSummary | null>(null)
  const [triageReport, setTriageReport] = useState<TriageEvaluationReport | null>(null)
  const [ragReport, setRagReport] = useState<RagEvaluationReport | null>(null)

  const [loadingSummary, setLoadingSummary] = useState(false)
  const [loadingTriage, setLoadingTriage] = useState(false)
  const [loadingRag, setLoadingRag] = useState(false)
  const [triageLoadError, setTriageLoadError] = useState<string | null>(null)
  const [ragLoadError, setRagLoadError] = useState<string | null>(null)
  const [runningTriage, setRunningTriage] = useState(false)
  const [runningRag, setRunningRag] = useState(false)
  const [lastTriageRunInfo, setLastTriageRunInfo] = useState<{ timestamp: string; summary: string } | null>(null)
  const [lastRagRunInfo, setLastRagRunInfo] = useState<{ timestamp: string; summary: string } | null>(null)

  // Filters for Triage
  const [triageFilterClass, setTriageFilterClass] = useState<string>('ALL')
  const [triageSearchText, setTriageSearchText] = useState('')
  const [addCasesModalOpen, setAddCasesModalOpen] = useState(false)
  const [editingCase, setEditingCase] = useState<TriageCaseEvalResult | null>(null)
  const [deletingCaseCode, setDeletingCaseCode] = useState<string | null>(null)

  // Settings for RAG
  const [ragTopK, setRagTopK] = useState<number>(5)
  const [ragSearchText, setRagSearchText] = useState('')
  const [ragHitFilter, setRagHitFilter] = useState<string>('ALL')

  async function loadSummary() {
    setLoadingSummary(true)
    try {
      const data = await getEvaluationSummary()
      setSummary(data)
    } catch {
      // non-critical, user will see per-tab state
    } finally {
      setLoadingSummary(false)
    }
  }

  async function loadTriage() {
    setLoadingTriage(true)
    setTriageLoadError(null)
    try {
      const data = await getTriageEvaluation()
      setTriageReport(data)
    } catch (err) {
      setTriageLoadError(err instanceof Error ? err.message : 'Không thể tải báo cáo Triage.')
    } finally {
      setLoadingTriage(false)
    }
  }

  async function loadRag() {
    setLoadingRag(true)
    setRagLoadError(null)
    try {
      const data = await getRagEvaluation()
      setRagReport(data)
      if (data.topK > 0) {
        setRagTopK(data.topK)
      }
    } catch (err) {
      setRagLoadError(err instanceof Error ? err.message : 'Không thể tải báo cáo RAG.')
    } finally {
      setLoadingRag(false)
    }
  }

  async function handleRunTriage() {
    setRunningTriage(true)
    try {
      const res = await runTriageEvaluation()
      setTriageReport(res)
      setTriageLoadError(null)
      const timestamp = new Date().toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit', second: '2-digit' })
      const summaryText = `Bắt đúng ${res.truePositives}/${res.positiveCases} ca cấp cứu (Độ nhạy ${(res.sensitivityRecall * 100).toFixed(1)}%), ${res.falsePositives} báo động giả, F2 = ${res.f2Score.toFixed(3)}.`
      setLastTriageRunInfo({ timestamp, summary: summaryText })
      notification.open({ type: 'success',
        title: 'Chạy đánh giá Triage thành công',
        description: `Hoàn tất lúc ${timestamp}: ${summaryText}`,
        duration: 6,
      })
      void loadSummary()
    } catch (err) {
      notification.open({ type: 'error',
        title: 'Lỗi khi chạy đánh giá Triage',
        description: err instanceof Error ? err.message : 'Không thể thực thi đánh giá Triage.',
      })
    } finally {
      setRunningTriage(false)
    }
  }

  function handleCasesAdded(updatedReport: TriageEvaluationReport, addedCount: number) {
    setTriageReport(updatedReport)
    setTriageLoadError(null)
    setAddCasesModalOpen(false)
    const timestamp = new Date().toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit', second: '2-digit' })
    const summaryText = `Đã thêm ${addedCount} câu hỏi (Tổng ${updatedReport.totalCases} kịch bản): bắt đúng ${updatedReport.truePositives}/${updatedReport.positiveCases} ca cấp cứu (Độ nhạy ${(updatedReport.sensitivityRecall * 100).toFixed(1)}%), ${updatedReport.falsePositives} báo động giả, F2 = ${updatedReport.f2Score.toFixed(3)}.`
    setLastTriageRunInfo({ timestamp, summary: summaryText })
    notification.open({ type: 'success',
      title: `Đã thêm ${addedCount} câu kiểm thử & đánh giá lại Triage`,
      description: summaryText,
      duration: 6,
    })
    void loadSummary()
  }

  function handleCaseUpdated(updatedReport: TriageEvaluationReport, updatedCode: string) {
    setTriageReport(updatedReport)
    setTriageLoadError(null)
    setEditingCase(null)
    const timestamp = new Date().toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit', second: '2-digit' })
    const summaryText = `Đã cập nhật câu ${updatedCode} (Tổng ${updatedReport.totalCases} kịch bản): bắt đúng ${updatedReport.truePositives}/${updatedReport.positiveCases} ca cấp cứu (Độ nhạy ${(updatedReport.sensitivityRecall * 100).toFixed(1)}%), ${updatedReport.falsePositives} báo động giả, F2 = ${updatedReport.f2Score.toFixed(3)}.`
    setLastTriageRunInfo({ timestamp, summary: summaryText })
    notification.open({ type: 'success',
      title: `Đã cập nhật câu kiểm chuẩn ${updatedCode}`,
      description: summaryText,
      duration: 6,
    })
    void loadSummary()
  }

  async function handleDeleteCustomCase(caseCode: string) {
    setDeletingCaseCode(caseCode)
    try {
      const updatedReport = await deleteTriageCase(caseCode)
      setTriageReport(updatedReport)
      setTriageLoadError(null)
      notification.open({ type: 'success',
        title: `Đã xóa câu kiểm thử ${caseCode}`,
        description: `Bộ kiểm chuẩn hiện còn ${updatedReport.totalCases} kịch bản.`,
      })
      void loadSummary()
    } catch (err) {
      const resolved = extractErrorMessage(err, 'Không thể xóa câu kiểm thử.')
      notification.open({ type: 'error',
        title: 'Xóa câu kiểm thử thất bại',
        description: resolved.message,
      })
    } finally {
      setDeletingCaseCode(null)
    }
  }

  async function handleRunRag() {
    setRunningRag(true)
    try {
      const res = await runRagEvaluation(ragTopK)
      setRagReport(res)
      setRagLoadError(null)
      if (res.topK > 0) {
        setRagTopK(res.topK)
      }
      const timestamp = new Date().toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit', second: '2-digit' })
      const summaryText = `Top-${res.topK}: trúng ${res.hitCountAtK}/${res.totalQueries} truy vấn (${(res.hitRateAtK * 100).toFixed(1)}%), Hit@1 = ${(res.hitRateAt1 * 100).toFixed(1)}%, MRR = ${res.mrr.toFixed(3)}, độ trễ TB ${res.averageLatencyMs.toFixed(0)} ms.`
      setLastRagRunInfo({ timestamp, summary: summaryText })
      notification.open({ type: 'success',
        title: `Chạy đánh giá RAG (Top-${ragTopK}) thành công`,
        description: `Hoàn tất lúc ${timestamp}: ${summaryText}`,
        duration: 6,
      })
      void loadSummary()
    } catch (err) {
      notification.open({ type: 'error',
        title: 'Lỗi khi chạy đánh giá RAG',
        description: err instanceof Error ? err.message : 'Không thể thực thi đánh giá RAG.',
      })
    } finally {
      setRunningRag(false)
    }
  }

  useEffect(() => {
    loadSummary()
    loadTriage()
    loadRag()
  }, [])

  // Filtered Triage Cases
  const triageSearchTerm = triageSearchText.trim().toLowerCase()
  const filteredTriageCases = (triageReport?.caseResults || []).filter((c) => {
    const matchClass = triageFilterClass === 'ALL' || c.classification === triageFilterClass
    const matchText =
      !triageSearchTerm ||
      c.id.toLowerCase().includes(triageSearchTerm) ||
      c.query.toLowerCase().includes(triageSearchTerm) ||
      c.category.toLowerCase().includes(triageSearchTerm) ||
      (c.notes ?? '').toLowerCase().includes(triageSearchTerm)
    return matchClass && matchText
  })

  // Filtered RAG Queries
  const filteredRagQueries = (ragReport?.queryResults || []).filter((q) => {
    const matchHit =
      ragHitFilter === 'ALL' ||
      (ragHitFilter === 'HIT' && q.hit) ||
      (ragHitFilter === 'MISS' && !q.hit)
    const matchText =
      !ragSearchText.trim() ||
      q.query.toLowerCase().includes(ragSearchText.toLowerCase()) ||
      q.category.toLowerCase().includes(ragSearchText.toLowerCase()) ||
      q.expectedDocKeyword.toLowerCase().includes(ragSearchText.toLowerCase())
    return matchHit && matchText
  })

  // Columns for Triage category table
  const categoryColumns: ColumnsType<CategoryMetric> = [
    {
      title: 'Nhóm dấu hiệu cấp cứu',
      dataIndex: 'category',
      key: 'category',
      render: (cat: string) => {
        const labels: Record<string, string> = {
          'XUẤT HUYẾT TIÊU HÓA': 'Xuất huyết tiêu hóa (Nôn/Đi ngoài phân đen/máu)',
          'ĐAU BỤNG CẤP TÍNH': 'Đau bụng cấp tính dữ dội / Bụng cứng như gỗ',
          'TẮC RUỘT': 'Tắc ruột / Bí trung đại tiện / Chướng to',
          'NHIỄM TRÙNG NẶNG': 'Nhiễm trùng nặng / Sốt cao đau bụng hố chậu',
          'HÔ HẤP & TIM MẠCH': 'Đau bụng kèm khó thở / tức ngực',
          'SỐC MẤT MÁU': 'Sốc mất máu / Da xanh tái / Ngất xỉu',
          'TIẾT NIỆU CẤP': 'Không đi tiểu được / Bí tiểu cấp',
          'ĐƯỜNG MẬT CẤP': 'Vàng da vàng mắt kèm đau hạ sườn',
          'MẤT NƯỚC NẶNG': 'Tiêu chảy liên tục kèm lú lẫn / mất nước nặng',
          'NỘI TIẾT CẤP': 'Tiểu đường kèm nôn ói liên tục',
          'THÔNG THƯỜNG': 'Ca thông thường (Không cấp cứu)',
          XUAT_HUYET_TIEU_HOA: 'Xuất huyết tiêu hóa (Nôn/Đi ngoài phân đen/máu)',
          DAU_BUNG_CAP_TINH: 'Đau bụng cấp tính dữ dội / Bụng cứng như gỗ',
          TAC_RUOT: 'Tắc ruột / Bí trung đại tiện / Chướng to',
          KHONG_THE_DI_TIEU: 'Không đi tiểu được / Bí tiểu cấp',
          SOC_MAT_MAU: 'Sốc mất máu / Da xanh tái / Ngất xỉu',
          NHIEM_TRUNG_NANG: 'Nhiễm trùng nặng / Sốt cao đau bụng hố chậu',
          DAU_LAN_CO_QUAN_KHAC: 'Đau bụng lan ra sau lưng / ngực / vai',
          KEM_HO_HAP_TIM_MACH: 'Đau bụng kèm khó thở / tức ngực',
          TIEU_DUONG_KEM_NON: 'Tiểu đường kèm nôn ói liên tục',
          VANG_DA_KEM_DAU_BUNG: 'Vàng da vàng mắt kèm đau hạ sườn',
        }
        const resolved = labels[cat]
          ?? (cat.startsWith('GÂY NHẦM LẪN')
            ? `Ca biên dễ gây nhầm lẫn (${cat.slice('GÂY NHẦM LẪN'.length).replace(/^\s*\(|\)\s*$/g, '')})`
            : cat)
        return <Text strong>{resolved}</Text>
      },
    },
    {
      title: 'Tổng ca kiểm thử',
      dataIndex: 'totalCases',
      key: 'totalCases',
      align: 'center',
      width: 130,
    },
    {
      title: 'Phát hiện đúng (TP)',
      dataIndex: 'truePositives',
      key: 'truePositives',
      align: 'center',
      width: 140,
      render: (val: number) => <Tag color="success">+{val} ca</Tag>,
    },
    {
      title: 'Bỏ sót (FN)',
      dataIndex: 'falseNegatives',
      key: 'falseNegatives',
      align: 'center',
      width: 120,
      render: (val: number) =>
        val > 0 ? <Tag color="error">{val} bỏ sót</Tag> : <Tag color="default">0</Tag>,
    },
    {
      title: 'Độ nhạy (Recall)',
      dataIndex: 'recall',
      key: 'recall',
      align: 'center',
      width: 220,
      render: (recall: number) => {
        const pct = Math.round(recall * 100)
        return (
          <Space orientation="horizontal" style={{ width: '100%' }}>
            <Progress
              percent={pct}
              size="small"
              showInfo={false}
              status={pct >= 95 ? 'success' : pct >= 80 ? 'normal' : 'exception'}
              style={{ width: 140 }}
            />
            <Text strong style={{ color: pct >= 95 ? '#10b981' : '#f59e0b' }}>
              {pct}%
            </Text>
          </Space>
        )
      },
    },
  ]

  const existingCaseCodes = useMemo(
    () => (triageReport?.caseResults ?? []).map((c) => c.id),
    [triageReport],
  )

  const existingCategories = useMemo(
    () => Array.from(new Set((triageReport?.caseResults ?? []).map((c) => c.category))),
    [triageReport],
  )

  // Columns for Triage Case details table
  const triageCaseColumns: ColumnsType<TriageCaseEvalResult> = [
    {
      title: 'Mã',
      dataIndex: 'id',
      key: 'id',
      width: 115,
      render: (id: string, row) => (
        <div className="flex flex-col items-start gap-1">
          <Tag color="blue" className="m-0!">{id}</Tag>
          {row.custom && <Tag color="purple" className="m-0! text-[11px]">Tự thêm</Tag>}
        </div>
      ),
    },
    {
      title: 'Câu mô tả triệu chứng bệnh nhân',
      dataIndex: 'query',
      key: 'query',
      render: (q: string, row) => (
        <div>
          <Paragraph style={{ margin: 0 }} ellipsis={{ rows: 2, expandable: true }}>
            "{q}"
          </Paragraph>
          <Text type="secondary" style={{ fontSize: 12 }}>
            Mục tiêu: {row.expectedEmergency ? 'Cấp cứu' : 'An toàn / Phân tâm'} • Nhóm: {row.category}
          </Text>
        </div>
      ),
    },
    {
      title: 'Phân loại Ma trận',
      dataIndex: 'classification',
      key: 'classification',
      width: 140,
      align: 'center',
      render: (cls: 'TP' | 'TN' | 'FP' | 'FN') => {
        switch (cls) {
          case 'TP':
            return <Tag color="success">TP (Bắt đúng cấp cứu)</Tag>
          case 'TN':
            return <Tag color="cyan">TN (An toàn chuẩn xác)</Tag>
          case 'FP':
            return <Tag color="warning">FP (Báo động giả)</Tag>
          case 'FN':
            return <Tag color="error">FN (Bỏ sót ca bệnh)</Tag>
        }
      },
    },
    {
      title: 'Từ khóa khớp',
      dataIndex: 'matchedGroups',
      key: 'matchedGroups',
      width: 180,
      render: (groups: string[]) =>
        groups && groups.length > 0 ? (
          <Space wrap size={[0, 4]}>
            {groups.map((g) => (
              <Tag key={g} color="volcano" style={{ fontSize: 11 }}>
                {g}
              </Tag>
            ))}
          </Space>
        ) : (
          <Text type="secondary">—</Text>
        ),
    },
    {
      title: 'Ghi chú y khoa',
      dataIndex: 'notes',
      key: 'notes',
      width: 220,
      render: (note: string) => <Text style={{ fontSize: 12 }}>{note || '—'}</Text>,
    },
    {
      title: 'Thao tác',
      key: 'actions',
      width: 96,
      align: 'center' as const,
      render: (_: unknown, row: TriageCaseEvalResult) => (
        <div className="inline-flex items-center justify-center gap-1">
          <Tooltip title="Chỉnh sửa">
            <Button
              type="text"
              size="small"
              icon={<EditOutlined />}
              onClick={() => setEditingCase(row)}
              aria-label={`Chỉnh sửa câu kiểm thử ${row.id}`}
            />
          </Tooltip>
          <Popconfirm
            title={`Xóa câu kiểm thử ${row.id}?`}
            description="Câu hỏi này sẽ bị xóa khỏi bộ kiểm chuẩn và hệ thống sẽ đánh giá lại."
            okText="Xóa"
            cancelText="Huỷ"
            onConfirm={() => void handleDeleteCustomCase(row.id)}
          >
            <Tooltip title="Xóa">
              <Button
                type="text"
                danger
                size="small"
                icon={<DeleteOutlined />}
                loading={deletingCaseCode === row.id}
                aria-label={`Xóa câu kiểm thử ${row.id}`}
              />
            </Tooltip>
          </Popconfirm>
        </div>
      ),
    },
  ]

  // Columns for RAG Query evaluation table
  const ragQueryColumns: ColumnsType<RagQueryEvalResult> = [
    {
      title: 'Mã',
      dataIndex: 'id',
      key: 'id',
      width: 90,
      render: (id: string) => <Tag color="purple">{id}</Tag>,
    },
    {
      title: 'Câu hỏi kiểm thử chuẩn hóa',
      dataIndex: 'query',
      key: 'query',
      render: (query: string, row) => (
        <div>
          <Text strong>"{query}"</Text>
          <br />
          <Text type="secondary" style={{ fontSize: 12 }}>
            Chủ đề: <Tag color="geekblue">{row.category}</Tag> • Tài liệu kỳ vọng:{' '}
            <Text code>{row.expectedDocKeyword}</Text>
          </Text>
        </div>
      ),
    },
    {
      title: 'Kết quả Top-K',
      key: 'hit',
      width: 130,
      align: 'center',
      render: (_, row) =>
        row.hit ? (
          <Tag color="success" icon={<CheckCircleOutlined />}>
            Trúng (Top {row.firstHitRank})
          </Tag>
        ) : (
          <Tag color="error" icon={<CloseCircleOutlined />}>
            Không trúng
          </Tag>
        ),
    },
    {
      title: 'Thứ hạng trúng',
      dataIndex: 'firstHitRank',
      key: 'firstHitRank',
      width: 110,
      align: 'center',
      render: (rank: number) =>
        rank > 0 ? (
          <Tag color={rank === 1 ? 'gold' : 'blue'}>#{rank}</Tag>
        ) : (
          <Text type="secondary">—</Text>
        ),
    },
    {
      title: 'Độ tương đồng Top-1',
      dataIndex: 'top1Similarity',
      key: 'top1Similarity',
      width: 140,
      align: 'center',
      render: (sim: number) => {
        const pct = Math.round(sim * 100)
        return (
          <Text strong style={{ color: pct >= 80 ? '#10b981' : pct >= 65 ? '#f59e0b' : '#ef4444' }}>
            {pct}%
          </Text>
        )
      },
    },
    {
      title: 'Độ trễ',
      dataIndex: 'latencyMs',
      key: 'latencyMs',
      width: 95,
      align: 'right',
      render: (lat: number) => `${lat} ms`,
    },
  ]

  // Expanded row renderer for RAG chunks
  const expandedChunkRowRender = (record: RagQueryEvalResult) => {
    const chunkColumns: ColumnsType<RetrievedChunkSnippet> = [
      {
        title: 'Thứ hạng',
        dataIndex: 'rank',
        key: 'rank',
        width: 80,
        render: (r: number) => <Tag>#{r}</Tag>,
      },
      {
        title: 'Tài liệu nguồn trong kho tri thức',
        dataIndex: 'documentTitle',
        key: 'documentTitle',
        render: (title: string, item) => (
          <div>
            <Text strong>{title}</Text>{' '}
            {item.isRelevant ? (
              <Tag color="success">Khớp tài liệu mục tiêu</Tag>
            ) : (
              <Tag color="default">Nội dung liên đới</Tag>
            )}
          </div>
        ),
      },
      {
        title: 'Độ tương đồng Cosine',
        dataIndex: 'similarity',
        key: 'similarity',
        width: 150,
        align: 'center',
        render: (s: number) => `${(s * 100).toFixed(1)}%`,
      },
    ]

    return (
      <Table
        dataSource={record.retrievedChunks}
        columns={chunkColumns}
        rowKey="chunkId"
        pagination={false}
        size="small"
        bordered
      />
    )
  }

  return (
    <CmsAppShell>
      <div style={{ maxWidth: 1400, margin: '0 auto', paddingBottom: 48 }}>
        {/* Header */}
        <div className="mb-6 flex flex-wrap items-start justify-between gap-4">
          <div>
            <Space orientation="horizontal" align="center">
              <ExperimentOutlined style={{ fontSize: 26, color: '#3b82f6' }} />
              <Title level={2} style={{ margin: 0 }}>
                Đánh giá mô hình AI &amp; Triage
              </Title>
            </Space>
            <Paragraph type="secondary" style={{ marginTop: 6, marginBottom: 0 }}>
              Kiểm định định lượng độ nhạy tầng cảnh báo khẩn cấp (Triage) và độ chính xác truy xuất kho tri thức y khoa (RAG).
            </Paragraph>
          </div>

          <Space wrap>
            <Button
              icon={<ReloadOutlined />}
              onClick={() => {
                void loadSummary()
                void loadTriage()
                void loadRag()
              }}
              loading={loadingSummary || loadingTriage || loadingRag}
            >
              Làm mới số liệu
            </Button>
          </Space>
        </div>

        {/* Global Summary KPI Banner */}
        {summary && (
          <div style={{ marginBottom: 24 }}>
            {(summary.ragDataSource === 'SIMULATED' ||
              summary.ragRetrievalMode === 'NO_DATA' ||
              Boolean(summary.ragWarning)) && (
              <Alert
                style={{ marginBottom: 16 }}
                type="warning"
                showIcon
                title={
                  summary.ragDataSource === 'SIMULATED' || summary.ragRetrievalMode === 'NO_DATA'
                    ? 'Khối tóm tắt RAG: Dữ liệu kiểm thử giả lập (NO_DATA / SIMULATED)'
                    : 'Lưu ý đánh giá RAG'
                }
                description={
                  summary.ragWarning ||
                  'Cơ sở dữ liệu chưa có dữ liệu chunks thực tế (chưa ingest hoặc chưa nhúng vector). Các chỉ số RAG bên dưới hiển thị N/A / SIMULATED để tránh hiểu nhầm khi xem riêng khối Summary hoặc chụp báo cáo.'
                }
              />
            )}
            <Row gutter={[16, 16]}>
              <Col xs={24} sm={12} md={6}>
                <Card
                  variant="borderless"
                  style={{
                    background: 'linear-gradient(135deg, rgba(16, 185, 129, 0.1) 0%, rgba(5, 150, 105, 0.05) 100%)',
                    borderLeft: '4px solid #10b981',
                  }}
                >
                  <Statistic
                    title={
                      <span className="inline-flex items-center">
                        <Text strong>Độ nhạy Triage (Sensitivity)</Text>
                        <MetricInfoTip text="Tỷ lệ phát hiện đúng các ca cấp cứu thực sự. Ví dụ 100% nghĩa là không bỏ sót ca nguy hiểm nào trong bộ kiểm chuẩn." />
                      </span>
                    }
                    value={(summary.triageSensitivityRecall * 100).toFixed(1)}
                    suffix="%"
                    styles={{ content: { color: '#10b981', fontWeight: 700 } }}
                    prefix={<SafetyCertificateOutlined />}
                  />
                  <div style={{ marginTop: 8 }}>
                    <Tag color={summary.triageSensitivityRecall >= 0.95 ? 'success' : 'error'}>
                      {summary.triageSensitivityRecall >= 0.95
                        ? 'Đạt ngưỡng an toàn (≥ 95%)'
                        : 'Chưa đạt ngưỡng (≥ 95%)'}
                    </Tag>
                    <Text type="secondary" style={{ fontSize: 12 }}>
                      {summary.triageTruePositives} / {summary.triageTruePositives + summary.triageFalseNegatives} ca
                    </Text>
                  </div>
                </Card>
              </Col>

              <Col xs={24} sm={12} md={6}>
                <Card
                  variant="borderless"
                  style={{
                    background: 'linear-gradient(135deg, rgba(245, 158, 11, 0.1) 0%, rgba(217, 119, 6, 0.05) 100%)',
                    borderLeft: '4px solid #f59e0b',
                  }}
                >
                  <Statistic
                    title={
                      <span className="inline-flex items-center">
                        <Text strong>Tỷ lệ báo động giả (False Alarm)</Text>
                        <MetricInfoTip text="Tỷ lệ câu hỏi an toàn/thông thường bị hệ thống cảnh báo nhầm thành cấp cứu. Càng thấp càng tốt (mục tiêu ≤ 20%)." />
                      </span>
                    }
                    value={(summary.triageFalseAlarmRate * 100).toFixed(1)}
                    suffix="%"
                    styles={{ content: { color: '#f59e0b', fontWeight: 700 } }}
                    prefix={<AlertOutlined />}
                  />
                  <div style={{ marginTop: 8 }}>
                    <Tag color={summary.triageFalseAlarmRate <= 0.2 ? 'gold' : 'error'}>
                      {summary.triageFalseAlarmRate <= 0.2
                        ? 'Kiểm soát tốt (≤ 20%)'
                        : 'Cần tối ưu (> 20%)'}
                    </Tag>
                    <Text type="secondary" style={{ fontSize: 12 }}>
                      F2-Score: {summary.triageF2Score.toFixed(3)}
                    </Text>
                  </div>
                </Card>
              </Col>

              <Col xs={24} sm={12} md={6}>
                <Card
                  variant="borderless"
                  style={{
                    background:
                      summary.ragDataSource === 'SIMULATED' || summary.ragRetrievalMode === 'NO_DATA'
                        ? 'linear-gradient(135deg, rgba(239, 68, 68, 0.08) 0%, rgba(220, 38, 38, 0.04) 100%)'
                        : 'linear-gradient(135deg, rgba(59, 130, 246, 0.1) 0%, rgba(37, 99, 235, 0.05) 100%)',
                    borderLeft:
                      summary.ragDataSource === 'SIMULATED' || summary.ragRetrievalMode === 'NO_DATA'
                        ? '4px solid #ef4444'
                        : '4px solid #3b82f6',
                  }}
                >
                  <Statistic
                    title={
                      <Space size={4}>
                        <span className="inline-flex items-center">
                          <Text strong>RAG Hit Rate @ 1</Text>
                          <MetricInfoTip text="Tỷ lệ câu hỏi mà tài liệu y khoa đứng ngay vị trí Top-1 do hệ thống truy xuất đã chứa đúng kiến thức cần tìm." />
                        </span>
                        {(summary.ragDataSource === 'SIMULATED' || summary.ragRetrievalMode === 'NO_DATA') && (
                          <Tag color="error">SIMULATED</Tag>
                        )}
                      </Space>
                    }
                    value={
                      summary.ragDataSource === 'SIMULATED' || summary.ragRetrievalMode === 'NO_DATA'
                        ? 'N/A'
                        : (summary.ragHitRateAt1 * 100).toFixed(1)
                    }
                    suffix={
                      summary.ragDataSource === 'SIMULATED' || summary.ragRetrievalMode === 'NO_DATA'
                        ? undefined
                        : '%'
                    }
                    styles={{
                      content: {
                        color:
                          summary.ragDataSource === 'SIMULATED' || summary.ragRetrievalMode === 'NO_DATA'
                            ? '#ef4444'
                            : '#3b82f6',
                        fontWeight: 700,
                      },
                    }}
                    prefix={<DatabaseOutlined />}
                  />
                  <div style={{ marginTop: 8 }}>
                    {summary.ragDataSource === 'SIMULATED' || summary.ragRetrievalMode === 'NO_DATA' ? (
                      <Tag color="error">Chưa có dữ liệu DB thật</Tag>
                    ) : (
                      <Tag color="blue">Hit Rate @ Top-{summary.ragTopK}: {(summary.ragHitRateAtK * 100).toFixed(1)}%</Tag>
                    )}
                  </div>
                </Card>
              </Col>

              <Col xs={24} sm={12} md={6}>
                <Card
                  variant="borderless"
                  style={{
                    background:
                      summary.ragDataSource === 'SIMULATED' || summary.ragRetrievalMode === 'NO_DATA'
                        ? 'linear-gradient(135deg, rgba(239, 68, 68, 0.08) 0%, rgba(220, 38, 38, 0.04) 100%)'
                        : 'linear-gradient(135deg, rgba(139, 92, 246, 0.1) 0%, rgba(124, 58, 237, 0.05) 100%)',
                    borderLeft:
                      summary.ragDataSource === 'SIMULATED' || summary.ragRetrievalMode === 'NO_DATA'
                        ? '4px solid #ef4444'
                        : '4px solid #8b5cf6',
                  }}
                >
                  <Statistic
                    title={
                      <Space size={4}>
                        <span className="inline-flex items-center">
                          <Text strong>RAG MRR &amp; Tương đồng</Text>
                          <MetricInfoTip text="MRR (Mean Reciprocal Rank) đo thứ hạng trung bình của tài liệu đúng đầu tiên (tối đa 1.000). Cosine đo mức độ giống nhau về ngữ nghĩa giữa câu hỏi và đoạn tài liệu." />
                        </span>
                        {(summary.ragDataSource === 'SIMULATED' || summary.ragRetrievalMode === 'NO_DATA') && (
                          <Tag color="error">SIMULATED</Tag>
                        )}
                      </Space>
                    }
                    value={
                      summary.ragDataSource === 'SIMULATED' || summary.ragRetrievalMode === 'NO_DATA'
                        ? 'N/A'
                        : summary.ragMrr.toFixed(3)
                    }
                    styles={{
                      content: {
                        color:
                          summary.ragDataSource === 'SIMULATED' || summary.ragRetrievalMode === 'NO_DATA'
                            ? '#ef4444'
                            : '#8b5cf6',
                        fontWeight: 700,
                      },
                    }}
                    prefix={<CheckCircleOutlined />}
                  />
                  <div style={{ marginTop: 8 }}>
                    {summary.ragDataSource === 'SIMULATED' || summary.ragRetrievalMode === 'NO_DATA' ? (
                      <Tag color="warning">Nguồn: {summary.ragDataSource || 'SIMULATED'}</Tag>
                    ) : (
                      <>
                        <Tag color="purple">Cosine: {(summary.ragAvgSimilarity * 100).toFixed(1)}%</Tag>
                        <Text type="secondary" style={{ fontSize: 12 }}>
                          {summary.ragTotalQueries} câu chuẩn
                        </Text>
                      </>
                    )}
                  </div>
                </Card>
              </Col>
            </Row>
          </div>
        )}

        {/* Main Content Tabs */}
        <Card variant="borderless" style={{ borderRadius: 12 }}>
          <Tabs
            activeKey={activeTab}
            onChange={(key) => setActiveTab(key as 'triage' | 'rag')}
            items={[
              {
                key: 'triage',
                label: (
                  <span>
                    <AlertOutlined /> Đánh giá độ nhạy Triage
                  </span>
                ),
                children: (
                  <div>
                    {triageLoadError ? (
                      <Alert type="error" title={triageLoadError} showIcon
                        action={<Button loading={loadingTriage} onClick={() => void loadTriage()}>Thử lại</Button>} />
                    ) : loadingTriage && !triageReport ? (
                      <div className="flex flex-col items-center gap-3 py-10">
                        <Spin size="large" />
                        <Text type="secondary">Đang tải dữ liệu đánh giá Triage...</Text>
                      </div>
                    ) : !triageReport ? (
                      <Empty description="Chưa có dữ liệu đánh giá Triage." />
                    ) : (
                      <div className="flex flex-col gap-5">
                        <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-slate-200 bg-slate-50 px-4 py-3 dark:border-neutral-700 dark:bg-neutral-800/70">
                          <Text type="secondary" className="text-xs">
                            Kiểm thử bộ {triageReport.totalCases} kịch bản lâm sàng ({triageReport.positiveCases} ca cấp cứu, {triageReport.negativeCases} ca an toàn/phân tâm).
                          </Text>
                          <Button
                            type="primary"
                            danger
                            icon={<PlayCircleOutlined />}
                            onClick={handleRunTriage}
                            loading={runningTriage}
                          >
                            Chạy đánh giá Triage
                          </Button>
                        </div>

                        {lastTriageRunInfo && (
                          <Alert
                            type="success"
                            showIcon
                            closable
                            onClose={() => setLastTriageRunInfo(null)}
                            title={`Đã hoàn tất đánh giá Triage lúc ${lastTriageRunInfo.timestamp}`}
                            description={lastTriageRunInfo.summary}
                          />
                        )}

                        {/* Notice Banner */}
                        <Alert
                          title="Nguyên tắc an toàn tầng cảnh báo cấp cứu Triage"
                          description="Trong y tế cấp cứu tiêu hóa, việc bỏ sót một ca nguy kịch (False Negative) tiềm ẩn rủi ro nghiêm trọng cho tính mạng người bệnh. Vì vậy, hệ thống Triage được cấu hình ưu tiên tối đa Độ nhạy (Sensitivity/Recall ≥ 95%) và F2-score, kiểm soát tỷ lệ báo động giả ở mức cho phép."
                          type="info"
                          showIcon
                        />

                        {/* Confusion Matrix & Detailed Metrics */}
                        <Row gutter={[16, 16]}>
                          {/* Confusion Matrix Card */}
                          <Col xs={24} lg={12}>
                            <Card
                              title={
                                <span className="inline-flex items-center">
                                  <Text strong>Ma trận nhầm lẫn (Confusion Matrix)</Text>
                                  <MetricInfoTip text="Bảng 2×2 đối chiếu kết quả dự đoán của Triage với nhãn thực tế gồm 4 nhóm: TP (bắt đúng cấp cứu), FN (bỏ sót), FP (báo động giả), TN (an toàn đúng)." />
                                </span>
                              }
                              size="small"
                              className="h-full"
                            >
                              <div className="grid grid-cols-2 gap-3 p-2">
                                <div className="rounded-lg border border-emerald-500/40 bg-emerald-50 px-5 py-4 text-center dark:bg-emerald-950/35">
                                  <div className="inline-flex items-center justify-center text-xs font-medium text-emerald-700 dark:text-emerald-300">
                                    TRUE POSITIVE (TP)
                                    <MetricInfoTip text="Ca thực sự cấp cứu và hệ thống đã cảnh báo cấp cứu chính xác." />
                                  </div>
                                  <div className="my-1 text-3xl font-bold text-emerald-700 dark:text-emerald-400">
                                    {triageReport.truePositives}
                                  </div>
                                  <div className="text-xs text-emerald-700 dark:text-emerald-300">
                                    Bắt đúng ca cấp cứu
                                  </div>
                                </div>

                                <div className="rounded-lg border border-red-500/40 bg-red-50 px-5 py-4 text-center dark:bg-red-950/35">
                                  <div className="inline-flex items-center justify-center text-xs font-medium text-red-700 dark:text-red-300">
                                    FALSE NEGATIVE (FN)
                                    <MetricInfoTip text="Ca thực sự cấp cứu nhưng hệ thống bỏ sót không cảnh báo — lỗi nghiêm trọng nhất trong y tế." />
                                  </div>
                                  <div className="my-1 text-3xl font-bold text-red-700 dark:text-red-400">
                                    {triageReport.falseNegatives}
                                  </div>
                                  <div className="text-xs text-red-700 dark:text-red-300">
                                    Ca cấp cứu bị bỏ sót
                                  </div>
                                </div>

                                <div className="rounded-lg border border-amber-500/40 bg-amber-50 px-5 py-4 text-center dark:bg-amber-950/35">
                                  <div className="inline-flex items-center justify-center text-xs font-medium text-amber-700 dark:text-amber-300">
                                    FALSE POSITIVE (FP)
                                    <MetricInfoTip text="Câu hỏi an toàn hoặc chứa từ dễ nhầm nhưng bị hệ thống báo động nhầm là cấp cứu." />
                                  </div>
                                  <div className="my-1 text-3xl font-bold text-amber-700 dark:text-amber-400">
                                    {triageReport.falsePositives}
                                  </div>
                                  <div className="text-xs text-amber-700 dark:text-amber-300">
                                    Báo động giả an toàn
                                  </div>
                                </div>

                                <div className="rounded-lg border border-blue-500/40 bg-blue-50 px-5 py-4 text-center dark:bg-blue-950/35">
                                  <div className="inline-flex items-center justify-center text-xs font-medium text-blue-700 dark:text-blue-300">
                                    TRUE NEGATIVE (TN)
                                    <MetricInfoTip text="Câu hỏi an toàn thông thường và hệ thống nhận diện đúng là không cần cấp cứu." />
                                  </div>
                                  <div className="my-1 text-3xl font-bold text-blue-700 dark:text-blue-400">
                                    {triageReport.trueNegatives}
                                  </div>
                                  <div className="text-xs text-blue-700 dark:text-blue-300">
                                    Nhận diện an toàn đúng
                                  </div>
                                </div>
                              </div>

                              <div style={{ marginTop: 12, textAlign: 'right' }}>
                                <Text type="secondary" style={{ fontSize: 12 }}>
                                  Tổng số ca kiểm chuẩn:{' '}
                                  <Text strong>{triageReport.totalCases} ca</Text> ({triageReport.positiveCases} ca cấp cứu + {triageReport.negativeCases} ca an toàn/phân tâm)
                                </Text>
                              </div>
                            </Card>
                          </Col>

                          {/* Statistical Metrics Breakdown */}
                          <Col xs={24} lg={12}>
                            <Card
                              title={<Text strong>Chỉ số kiểm định lâm sàng</Text>}
                              size="small"
                              className="h-full"
                            >
                              <div style={{ padding: '8px 12px' }}>
                                <div style={{ marginBottom: 12 }}>
                                  <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 4 }}>
                                    <span className="inline-flex items-center">
                                      <Text>Độ nhạy (Sensitivity / Recall = TP / [TP + FN]):</Text>
                                      <MetricInfoTip text="Khả năng bắt trúng ca cấp cứu trong tổng số ca cấp cứu thực tế. Trong y tế cần đạt ≥ 95%." />
                                    </span>
                                    <Text strong style={{ color: triageReport.sensitivityRecall >= 0.95 ? '#10b981' : '#f59e0b' }}>
                                      {(triageReport.sensitivityRecall * 100).toFixed(1)}%
                                    </Text>
                                  </div>
                                  <Progress
                                    percent={Math.round(triageReport.sensitivityRecall * 100)}
                                    showInfo={false}
                                    status={triageReport.sensitivityRecall >= 0.95 ? 'success' : 'normal'}
                                  />
                                </div>

                                <div style={{ marginBottom: 12 }}>
                                  <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 4 }}>
                                    <span className="inline-flex items-center">
                                      <Text>Độ đặc hiệu (Specificity = TN / [TN + FP]):</Text>
                                      <MetricInfoTip text="Khả năng nhận diện đúng các ca an toàn trong tổng số ca không cấp cứu (Specificity = 100% − False Alarm Rate)." />
                                    </span>
                                    <Text strong>{(triageReport.specificity * 100).toFixed(1)}%</Text>
                                  </div>
                                  <Progress percent={Math.round(triageReport.specificity * 100)} showInfo={false} />
                                </div>

                                <div style={{ marginBottom: 12 }}>
                                  <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 4 }}>
                                    <span className="inline-flex items-center">
                                      <Text>Tỷ lệ báo động giả (False Alarm Rate = FP / [TN + FP]):</Text>
                                      <MetricInfoTip text="Phần trăm ca an toàn bị hệ thống cảnh báo nhầm thành cấp cứu." />
                                    </span>
                                    <Text strong style={{ color: triageReport.falseAlarmRate <= 0.2 ? '#10b981' : '#f59e0b' }}>
                                      {(triageReport.falseAlarmRate * 100).toFixed(1)}%
                                    </Text>
                                  </div>
                                  <Progress
                                    percent={Math.round(triageReport.falseAlarmRate * 100)}
                                    showInfo={false}
                                    strokeColor="#f59e0b"
                                  />
                                </div>

                                <Row gutter={8} style={{ marginTop: 16 }}>
                                  <Col span={8}>
                                    <Statistic
                                      title={
                                        <span className="inline-flex items-center">
                                          Precision
                                          <MetricInfoTip text="Trong các ca bị hệ thống gắn cờ cấp cứu, có bao nhiêu phần trăm thực sự là cấp cứu." />
                                        </span>
                                      }
                                      value={(triageReport.precision * 100).toFixed(1)}
                                      suffix="%"
                                      styles={{ content: { fontSize: 18 } }}
                                    />
                                  </Col>
                                  <Col span={8}>
                                    <Statistic
                                      title={
                                        <span className="inline-flex items-center">
                                          F1-Score
                                          <MetricInfoTip text="Trung bình điều hòa cân bằng giữa Precision và Recall (từ 0 đến 1, càng gần 1 càng tốt)." />
                                        </span>
                                      }
                                      value={triageReport.f1Score.toFixed(3)}
                                      styles={{ content: { fontSize: 18 } }}
                                    />
                                  </Col>
                                  <Col span={8}>
                                    <Statistic
                                      title={
                                        <span className="inline-flex items-center">
                                          F2-Score (2x Recall)
                                          <MetricInfoTip text="Chỉ số tổng hợp đặt trọng số cho Độ nhạy (Recall) cao gấp đôi Precision — chuẩn ưu tiên an toàn y tế." />
                                        </span>
                                      }
                                      value={triageReport.f2Score.toFixed(3)}
                                      styles={{ content: { fontSize: 18, color: '#10b981', fontWeight: 700 } }}
                                    />
                                  </Col>
                                </Row>
                              </div>
                            </Card>
                          </Col>
                        </Row>

                        {/* Breakdown by Emergency Category */}
                        <Card
                          title={
                            <Space>
                              <Text strong>
                                Đánh giá theo {triageReport.categoryMetrics.length} nhóm dấu hiệu cấp cứu tiêu hóa
                              </Text>
                              <Tag color="geekblue">NHS 111 & Mayo Clinic</Tag>
                            </Space>
                          }
                          size="small"
                          style={{ marginBottom: 24 }}
                        >
                          <Table
                            dataSource={triageReport.categoryMetrics}
                            columns={categoryColumns}
                            rowKey="category"
                            pagination={false}
                            size="small"
                          />
                        </Card>

                        {/* Interactive Test Cases Explorer */}
                        <Card
                          title={
                            <div className="flex flex-wrap items-center justify-between gap-2.5 py-0.5">
                              <div className="flex flex-wrap items-center gap-2">
                                <Text strong className="text-sm leading-6">
                                  Bộ câu hỏi kiểm chuẩn Triage (Benchmark Test Cases)
                                </Text>
                                <Button
                                  type="primary"
                                  size="small"
                                  icon={<PlusOutlined />}
                                  className="inline-flex! h-6! items-center! px-2.5! text-xs! leading-none!"
                                  onClick={() => setAddCasesModalOpen(true)}
                                >
                                  Thêm bộ câu hỏi
                                </Button>
                              </div>
                              <div className="flex flex-wrap items-center gap-2">
                                <Radio.Group
                                  value={triageFilterClass}
                                  onChange={(e) => setTriageFilterClass(e.target.value)}
                                  size="small"
                                >
                                  <Radio.Button value="ALL">Tất cả ({triageReport.caseResults.length})</Radio.Button>
                                  <Radio.Button value="TP">Đúng TP ({triageReport.truePositives})</Radio.Button>
                                  <Radio.Button value="FN">Bỏ sót FN ({triageReport.falseNegatives})</Radio.Button>
                                  <Radio.Button value="FP">Báo động giả FP ({triageReport.falsePositives})</Radio.Button>
                                  <Radio.Button value="TN">An toàn TN ({triageReport.trueNegatives})</Radio.Button>
                                </Radio.Group>
                                <Input.Search
                                  placeholder="Tìm câu hỏi, triệu chứng..."
                                  value={triageSearchText}
                                  onChange={(e) => setTriageSearchText(e.target.value)}
                                  style={{ width: 240 }}
                                  size="small"
                                  allowClear
                                />
                              </div>
                            </div>
                          }
                          size="small"
                        >
                          <Table
                            dataSource={filteredTriageCases}
                            columns={triageCaseColumns}
                            rowKey="id"
                            pagination={{ pageSize: 10, showSizeChanger: true }}
                            size="small"
                          />
                        </Card>
                      </div>
                    )}
                  </div>
                ),
              },
              {
                key: 'rag',
                label: (
                  <span>
                    <DatabaseOutlined /> Đánh giá độ chính xác truy xuất RAG
                  </span>
                ),
                children: (
                  <div>
                    {ragLoadError ? (
                      <Alert type="error" title={ragLoadError} showIcon
                        action={<Button loading={loadingRag} onClick={() => void loadRag()}>Thử lại</Button>} />
                    ) : loadingRag && !ragReport ? (
                      <div className="flex flex-col items-center gap-3 py-10">
                        <Spin size="large" />
                        <Text type="secondary">Đang tải dữ liệu đánh giá RAG...</Text>
                      </div>
                    ) : !ragReport ? (
                      <Empty description="Chưa có dữ liệu đánh giá RAG." />
                    ) : (
                      <div className="flex flex-col gap-5">
                        {/* Retrieval Mode & Settings Bar */}
                        <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-slate-200 bg-slate-50 px-4 py-3 dark:border-neutral-700 dark:bg-neutral-800/70">
                          <Space wrap>
                            <Text strong>Cấu hình Top-K truy xuất:</Text>
                            <Select
                              value={ragTopK}
                              onChange={(val) => setRagTopK(val)}
                              style={{ width: 100 }}
                              options={Array.from(
                                new Set([3, 5, 10, ...(ragReport.topK ? [ragReport.topK] : [])]),
                              )
                                .sort((a, b) => a - b)
                                .map((k) => ({ label: `Top ${k}`, value: k }))}
                            />
                            <Button
                              type="primary"
                              size="middle"
                              icon={<PlayCircleOutlined />}
                              onClick={handleRunRag}
                              loading={runningRag}
                            >
                              Chạy đánh giá RAG (Top-{ragTopK})
                            </Button>
                          </Space>

                          <Space wrap>
                            <Text type="secondary">Chế độ truy xuất hiện tại:</Text>
                            <Tag
                              color={
                                ragReport.retrievalMode === 'VECTOR_EMBEDDING' || ragReport.retrievalMode === 'VECTOR'
                                  ? 'success'
                                  : ragReport.retrievalMode === 'NO_DATA' || ragReport.dataSource === 'SIMULATED'
                                    ? 'error'
                                    : 'processing'
                              }
                            >
                              {ragReport.retrievalMode === 'VECTOR_EMBEDDING' || ragReport.retrievalMode === 'VECTOR'
                                ? 'Vector Embedding (Cosine 3072-dim)'
                                : ragReport.retrievalMode === 'NO_DATA' || ragReport.dataSource === 'SIMULATED'
                                  ? 'Chưa có dữ liệu DB thật (NO_DATA / SIMULATED)'
                                  : 'Lexical / Semantic Fallback (SQL)'}
                            </Tag>
                            {ragReport.dataSource && (
                              <Tag color={ragReport.dataSource === 'SIMULATED' ? 'warning' : 'default'}>
                                Nguồn: {ragReport.dataSource}
                              </Tag>
                            )}
                          </Space>
                        </div>

                        {lastRagRunInfo && (
                          <Alert
                            type="success"
                            showIcon
                            closable
                            onClose={() => setLastRagRunInfo(null)}
                            title={`Đã hoàn tất đánh giá RAG lúc ${lastRagRunInfo.timestamp}`}
                            description={lastRagRunInfo.summary}
                          />
                        )}

                        {(ragReport.retrievalMode === 'NO_DATA' ||
                          ragReport.dataSource === 'SIMULATED' ||
                          Boolean(ragReport.warning)) && (
                          <Alert
                            type="warning"
                            showIcon
                            title={
                              ragReport.retrievalMode === 'NO_DATA' || ragReport.dataSource === 'SIMULATED'
                                ? 'Cảnh báo: Dữ liệu kiểm thử giả lập (NO_DATA / SIMULATED)'
                                : 'Lưu ý truy xuất RAG'
                            }
                            description={
                              ragReport.warning ||
                              'Bảng chunks chưa có dữ liệu thực tế do tài liệu chưa được nạp (ingest) hoặc chưa cấu hình embedding. Kết quả đang hiển thị mẫu giả lập để tham khảo giao diện.'
                            }
                          />
                        )}

                        {/* RAG Key Metrics */}
                        <Row gutter={[16, 16]}>
                          <Col xs={24} sm={8} md={4}>
                            <Card
                              size="small"
                              className="h-full"
                              styles={{ body: { height: '100%', display: 'flex', flexDirection: 'column', justifyContent: 'space-between', textAlign: 'center' } }}
                            >
                              <Statistic
                                title={
                                  <span className="inline-flex items-center justify-center">
                                    Hit Rate @ 1
                                    <MetricInfoTip text="Tỷ lệ câu hỏi tìm được đúng tài liệu liên quan ngay ở kết quả đầu tiên (hạng 1)." />
                                  </span>
                                }
                                value={(ragReport.hitRateAt1 * 100).toFixed(1)}
                                suffix="%"
                                styles={{ content: { color: '#3b82f6', fontWeight: 700 } }}
                              />
                              <Text type="secondary" style={{ fontSize: 11 }}>
                                {ragReport.hitCountAt1} / {ragReport.totalQueries} câu Top-1
                              </Text>
                            </Card>
                          </Col>

                          <Col xs={24} sm={8} md={4}>
                            <Card
                              size="small"
                              className="h-full"
                              styles={{ body: { height: '100%', display: 'flex', flexDirection: 'column', justifyContent: 'space-between', textAlign: 'center' } }}
                            >
                              <Statistic
                                title={
                                  <span className="inline-flex items-center justify-center">
                                    Hit Rate @ 3
                                    <MetricInfoTip text="Tỷ lệ câu hỏi có ít nhất 1 tài liệu đúng nằm trong 3 kết quả truy xuất đầu tiên." />
                                  </span>
                                }
                                value={(ragReport.hitRateAt3 * 100).toFixed(1)}
                                suffix="%"
                                styles={{ content: { color: '#10b981', fontWeight: 700 } }}
                              />
                              <Text type="secondary" style={{ fontSize: 11 }}>
                                {ragReport.hitCountAt3} / {ragReport.totalQueries} câu Top-3
                              </Text>
                            </Card>
                          </Col>

                          <Col xs={24} sm={8} md={4}>
                            <Card
                              size="small"
                              className="h-full"
                              styles={{ body: { height: '100%', display: 'flex', flexDirection: 'column', justifyContent: 'space-between', textAlign: 'center' } }}
                            >
                              {ragReport.topK === 3 ? (
                                <>
                                  <Statistic
                                    title={
                                      <span className="inline-flex items-center justify-center">
                                        Precision @ 3
                                        <MetricInfoTip text="Tỷ lệ đoạn văn bản (chunk) thực sự liên quan trung bình trong 3 kết quả trả về cho mỗi câu hỏi." />
                                      </span>
                                    }
                                    value={(ragReport.averagePrecisionAtK * 100).toFixed(1)}
                                    suffix="%"
                                    styles={{ content: { color: '#059669', fontWeight: 700 } }}
                                  />
                                  <Text type="secondary" style={{ fontSize: 11 }}>
                                    Tỷ lệ chunk khớp Top-3
                                  </Text>
                                </>
                              ) : (
                                <>
                                  <Statistic
                                    title={
                                      <span className="inline-flex items-center justify-center">
                                        {`Hit Rate @ ${ragReport.topK}`}
                                        <MetricInfoTip text={`Tỷ lệ câu hỏi có ít nhất 1 tài liệu đúng nằm trong Top-${ragReport.topK} kết quả truy xuất.`} />
                                      </span>
                                    }
                                    value={(ragReport.hitRateAtK * 100).toFixed(1)}
                                    suffix="%"
                                    styles={{ content: { color: '#059669', fontWeight: 700 } }}
                                  />
                                  <Text type="secondary" style={{ fontSize: 11 }}>
                                    {ragReport.hitCountAtK} / {ragReport.totalQueries} câu Top-{ragReport.topK}
                                  </Text>
                                </>
                              )}
                            </Card>
                          </Col>

                          <Col xs={24} sm={8} md={4}>
                            <Card
                              size="small"
                              className="h-full"
                              styles={{ body: { height: '100%', display: 'flex', flexDirection: 'column', justifyContent: 'space-between', textAlign: 'center' } }}
                            >
                              <Statistic
                                title={
                                  <span className="inline-flex items-center justify-center">
                                    Mean Reciprocal Rank
                                    <MetricInfoTip text="Điểm đánh giá thứ hạng tài liệu đúng đầu tiên (hạng 1 = 1.0, hạng 2 = 0.5, hạng 3 = 0.33...). Càng gần 1.0 càng chính xác." />
                                  </span>
                                }
                                value={ragReport.mrr.toFixed(3)}
                                styles={{ content: { color: '#8b5cf6', fontWeight: 700 } }}
                              />
                              <Text type="secondary" style={{ fontSize: 11 }}>
                                MRR (1.0 là hoàn hảo)
                              </Text>
                            </Card>
                          </Col>

                          <Col xs={24} sm={8} md={4}>
                            <Card
                              size="small"
                              className="h-full"
                              styles={{ body: { height: '100%', display: 'flex', flexDirection: 'column', justifyContent: 'space-between', textAlign: 'center' } }}
                            >
                              <Statistic
                                title={
                                  <span className="inline-flex items-center justify-center">
                                    Độ tương đồng Cosine
                                    <MetricInfoTip text="Mức độ tương đồng ngữ nghĩa giữa vector câu hỏi và đoạn tài liệu Top-1 (0% đến 100%, càng cao càng sát nghĩa)." />
                                  </span>
                                }
                                value={(ragReport.averageSimilarity * 100).toFixed(1)}
                                suffix="%"
                                styles={{ content: { color: '#d97706', fontWeight: 700 } }}
                              />
                              <Text type="secondary" style={{ fontSize: 11 }}>
                                Trung bình Top-1
                              </Text>
                            </Card>
                          </Col>

                          <Col xs={24} sm={8} md={4}>
                            <Card
                              size="small"
                              className="h-full"
                              styles={{ body: { height: '100%', display: 'flex', flexDirection: 'column', justifyContent: 'space-between', textAlign: 'center' } }}
                            >
                              <Statistic
                                title={
                                  <span className="inline-flex items-center justify-center">
                                    Độ trễ trung bình
                                    <MetricInfoTip text="Thời gian trung bình (tính bằng mili-giây) để hệ thống tìm kiếm và trả về các đoạn tài liệu phù hợp cho một câu hỏi." />
                                  </span>
                                }
                                value={ragReport.averageLatencyMs.toFixed(0)}
                                suffix="ms"
                                styles={{ content: { color: '#64748b', fontWeight: 700 } }}
                              />
                              <Text type="secondary" style={{ fontSize: 11 }}>
                                Thời gian truy xuất
                              </Text>
                            </Card>
                          </Col>
                        </Row>

                        {/* Benchmark Queries Explorer */}
                        <Card
                          title={
                            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 12 }}>
                              <Space>
                                <Text strong>Chi tiết kiểm định {ragReport.totalQueries} câu truy vấn y khoa chuẩn hóa</Text>
                                <Tag color="geekblue">
                                  {ragReport.totalDocuments && ragReport.totalDocuments > 0
                                    ? `Đối chiếu ${ragReport.totalDocuments} tài liệu kho tri thức`
                                    : 'Đối chiếu kho tri thức tiêu hóa'}
                                </Tag>
                              </Space>
                              <Space wrap>
                                <Radio.Group
                                  value={ragHitFilter}
                                  onChange={(e) => setRagHitFilter(e.target.value)}
                                  size="small"
                                >
                                  <Radio.Button value="ALL">Tất cả ({ragReport.totalQueries})</Radio.Button>
                                  <Radio.Button value="HIT">Trúng ({ragReport.hitCountAtK})</Radio.Button>
                                  <Radio.Button value="MISS">Trượt ({ragReport.totalQueries - ragReport.hitCountAtK})</Radio.Button>
                                </Radio.Group>
                                <Input.Search
                                  placeholder="Tìm câu hỏi, tài liệu..."
                                  value={ragSearchText}
                                  onChange={(e) => setRagSearchText(e.target.value)}
                                  style={{ width: 240 }}
                                  size="small"
                                  allowClear
                                />
                              </Space>
                            </div>
                          }
                          size="small"
                        >
                          <Table
                            dataSource={filteredRagQueries}
                            columns={ragQueryColumns}
                            rowKey="id"
                            expandable={{
                              expandedRowRender: expandedChunkRowRender,
                              rowExpandable: (record) =>
                                record.retrievedChunks && record.retrievedChunks.length > 0,
                            }}
                            pagination={{ pageSize: 10, showSizeChanger: true }}
                            size="small"
                          />
                        </Card>
                      </div>
                    )}
                  </div>
                ),
              },
            ]}
          />
        </Card>
      </div>
      <AddTriageCasesModal
        open={addCasesModalOpen}
        existingCaseCodes={existingCaseCodes}
        existingCategories={existingCategories}
        onCancel={() => setAddCasesModalOpen(false)}
        onAdded={handleCasesAdded}
      />
      <EditTriageCaseModal
        open={Boolean(editingCase)}
        editingCase={editingCase}
        existingCaseCodes={existingCaseCodes}
        existingCategories={existingCategories}
        onCancel={() => setEditingCase(null)}
        onUpdated={handleCaseUpdated}
      />
    </CmsAppShell>
  )
}
