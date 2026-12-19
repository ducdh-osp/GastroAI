import { UndoOutlined } from '@ant-design/icons'
import { Alert, Button, Spin, Table, Typography } from 'antd'
import { usePatientFeedback } from '../../hooks/usePatientFeedback'
import type { ColumnsType } from 'antd/es/table'
import { useEffect, useState } from 'react'
import { listBristolTrash, restoreBristolLog } from '../../api/bristol'
import type { BristolTrashItem, BristolTrashPage } from '../../api/bristol'
import { BRISTOL_TYPE_LABELS } from '../../constants/bristol'
import { useInFlightGuard } from '../../hooks/useInFlightGuard'
import { formatDateTime } from '../../lib/format'

const { Text } = Typography
const PAGE_SIZE = 20
/** UC0020 - so ngay con lai truoc khi bi xoa han, tinh tu purgeAt. Lam tron len (ceil) de
 * "con 0 ngay" chi hien thi dung luc sap het han trong hom nay, khong phai da qua han. */
function daysRemaining(purgeAt: string): number {
  const diffMs = new Date(purgeAt).getTime() - Date.now()
  return Math.max(0, Math.ceil(diffMs / (1000 * 60 * 60 * 24)))
}

interface BristolTrashTableProps {
  /** Goi khi khoi phuc thanh cong - de trang cha tai lai danh sach ghi nhan chinh. */
  onRestored?: () => void
}

export function BristolTrashTable({ onRestored }: BristolTrashTableProps) {
  const message = usePatientFeedback()
  const [items, setItems] = useState<BristolTrashItem[]>([])
  const [loading, setLoading] = useState(true)
  const [page, setPage] = useState(0)
  const [total, setTotal] = useState(0)
  const [error, setError] = useState<string | null>(null)
  const restoreGuard = useInFlightGuard<number>()

  function reload(targetPage = page) {
    setLoading(true)
    setError(null)
    listBristolTrash(targetPage, PAGE_SIZE)
      .then((result: BristolTrashPage) => {
        // Khoi phuc muc cuoi cung cua 1 trang -> trang do rong, lui ve trang truoc.
        if (result.items.length === 0 && targetPage > 0) {
          setPage(targetPage - 1)
          reload(targetPage - 1)
          return
        }
        setItems(result.items)
        setTotal(result.totalElements)
        setPage(targetPage)
      })
      .catch((err: unknown) => setError(err instanceof Error ? err.message : 'Không thể tải thùng rác.'))
      .finally(() => setLoading(false))
  }

  useEffect(() => {
    reload()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  async function handleRestore(id: number) {
    await restoreGuard.run(id, async () => {
      try {
        await restoreBristolLog(id)
        reload()
        onRestored?.()
        message.success('Đã khôi phục ghi nhận Bristol.')
      } catch (err) {
        // UC0020 - 409 (qua han 30 ngay) hien thi thang message.error, roi tai lai thung rac
        // de dong qua han bien mat (da bi job don dep xoa hoac se som bi xoa).
        message.error(err instanceof Error ? err.message : 'Không thể khôi phục.')
        reload()
      }
    })
  }

  const columns: ColumnsType<BristolTrashItem> = [
    {
      title: 'Phân loại', dataIndex: ['entry', 'bristolType'], key: 'bristolType',
      render: (val: number) => BRISTOL_TYPE_LABELS[val] ?? `Loại ${val}`,
    },
    { title: 'Đã xoá lúc', dataIndex: 'deletedAt', key: 'deletedAt', width: 180, render: formatDateTime },
    {
      title: 'Hạn khôi phục', key: 'purgeAt', width: 140,
      render: (_, record) => {
        const remaining = daysRemaining(record.purgeAt)
        return remaining > 0 ? `Còn ${remaining} ngày` : <Text type="danger">Sắp bị xoá</Text>
      },
    },
    {
      title: '', key: 'actions', width: 100,
      render: (_, record) => (
        <Button
          size="small"
          icon={<UndoOutlined />}
          loading={restoreGuard.inFlightId === record.entry.id}
          disabled={restoreGuard.inFlightId !== null && restoreGuard.inFlightId !== record.entry.id}
          onClick={() => handleRestore(record.entry.id)}
        >
          Khôi phục
        </Button>
      ),
    },
  ]

  return (
    <>
      {error && <Alert type="error" message={error} showIcon className="mb-4" />}
      <Spin spinning={loading}>
        <Table<BristolTrashItem>
          columns={columns}
          dataSource={items}
          rowKey={(record) => record.entry.id}
          size="small"
          pagination={{
            current: page + 1,
            pageSize: PAGE_SIZE,
            total,
            hideOnSinglePage: true,
            showSizeChanger: false,
            showTotal: (t) => `${t} mục trong thùng rác`,
            onChange: (p) => reload(p - 1),
          }}
          locale={{ emptyText: 'Thùng rác trống' }}
        />
      </Spin>
    </>
  )
}
