import React from 'react';
import ReactDOM from 'react-dom/client';
import { ConfigProvider } from 'antd';
import zhCN from 'antd/locale/zh_CN';
import App from './App';
import './style.css';

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <ConfigProvider
      locale={zhCN}
      theme={{
        token: {
          colorPrimary: '#006335',
          colorLink: '#006335',
          colorText: '#192c22',
          colorBorder: '#bfcabf',
          borderRadius: 5,
          fontFamily: 'Inter, "Microsoft YaHei UI", sans-serif',
          fontSize: 15,
          controlHeight: 40,
        },
        components: {
          Table: {
            headerBg: '#dfebdc',
            headerColor: '#1a3421',
            borderColor: '#d4dfd4',
            cellPaddingBlock: 17,
          },
        },
      }}
    >
      <App />
    </ConfigProvider>
  </React.StrictMode>,
);
