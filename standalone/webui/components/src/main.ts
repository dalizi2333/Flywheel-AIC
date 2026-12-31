import { createApp } from 'vue'
import './theme.css'
import MotionLab from './MotionLab.vue'

declare global {
    interface Window {
        aicSend?: (action: string) => void
    }
}

const app = createApp(MotionLab)
app.config.errorHandler = reason => {
    window.aicSend?.('error:' + String(reason).slice(0,220))
    console.error(reason)
}
app.mount('#app')
