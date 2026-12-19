import { App } from 'antd'
import type { ArgsProps } from 'antd/es/notification/interface'
import { useMemo, type Key, type ReactNode } from 'react'

type FeedbackOptions = Pick<ArgsProps, 'key' | 'description' | 'actions'>

/** Shared action feedback for Patient and CMS, provided by the root Ant Design App. */
export function useAppFeedback(scope = 'app') {
  const { notification } = App.useApp()
  return useMemo(() => {
    const show = (type: 'success' | 'error' | 'warning' | 'info', title: ReactNode,
      duration: number, options?: FeedbackOptions) => notification.open({
        ...options,
        key: options?.key ?? (typeof title === 'string' ? `${scope}:${type}:${title}` : undefined),
        type, title, duration, placement: 'topRight',
      })
    return {
      success: (title: ReactNode, duration = 3, options?: FeedbackOptions) => show('success', title, duration, options),
      error: (title: ReactNode, duration = 6, options?: FeedbackOptions) => show('error', title, duration, options),
      warning: (title: ReactNode, duration = 6, options?: FeedbackOptions) => show('warning', title, duration, options),
      info: (title: ReactNode, duration = 3, options?: FeedbackOptions) => show('info', title, duration, options),
      open: (options: ArgsProps) => notification.open({
        duration: options.type === 'success' || options.type === 'info' ? 3 : 6,
        key: typeof options.title === 'string' ? `${scope}:${options.type}:${options.title}` : undefined,
        ...options,
        placement: 'topRight',
      }),
      destroy: (key?: Key) => notification.destroy(key),
    }
  }, [notification, scope])
}
