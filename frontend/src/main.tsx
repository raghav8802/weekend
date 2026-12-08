import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter, Route, Routes } from 'react-router-dom'
import './index.css'
import { Layout } from './components/Layout'
import { SiteProvider } from './site'
import { SearchPage } from './pages/SearchPage'
import { PropertyPage } from './pages/PropertyPage'
import { BookPage } from './pages/BookPage'
import { BookingPage } from './pages/BookingPage'
import { AccountPage } from './pages/AccountPage'
import { HostLoginPage } from './pages/HostLoginPage'
import { HostPage } from './pages/HostPage'
import { AdminPage } from './pages/AdminPage'
import { ListYourFarmhousePage } from './pages/ListYourFarmhousePage'
import { HowItWorksPage } from './pages/HowItWorksPage'
import { NotFound } from './pages/NotFound'
import { ContactPage, HelpPage, PrivacyPage, RefundPolicyPage, TermsPage } from './pages/InfoPages'

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <BrowserRouter>
      <SiteProvider>
        <Routes>
          <Route element={<Layout />}>
            <Route index element={<SearchPage />} />
            <Route path="farmhouse/:slug" element={<PropertyPage />} />
            <Route path="farmhouse/:slug/book" element={<BookPage />} />
            <Route path="bookings/:ref" element={<BookingPage />} />
            <Route path="account" element={<AccountPage />} />
            <Route path="host" element={<HostLoginPage />} />
            <Route path="host/:propertyId" element={<HostPage />} />
            <Route path="admin" element={<AdminPage />} />
            <Route path="list-your-farmhouse" element={<ListYourFarmhousePage />} />
            <Route path="how-it-works" element={<HowItWorksPage />} />
            <Route path="farmhouses-in/:areaSlug" element={<SearchPage />} />
            <Route path="help" element={<HelpPage />} />
            <Route path="contact" element={<ContactPage />} />
            <Route path="terms" element={<TermsPage />} />
            <Route path="privacy" element={<PrivacyPage />} />
            <Route path="refund-policy" element={<RefundPolicyPage />} />
            <Route path="*" element={<NotFound />} />
          </Route>
        </Routes>
      </SiteProvider>
    </BrowserRouter>
  </StrictMode>,
)

// Installable app: cache the shell so it opens fast and works on a weak connection.
if ('serviceWorker' in navigator && import.meta.env.PROD) {
  window.addEventListener('load', () => {
    navigator.serviceWorker.register('/sw.js').catch(() => {
      // Not critical: the site works without it.
    })
  })
}
