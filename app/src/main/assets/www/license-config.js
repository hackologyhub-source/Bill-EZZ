/* Edit this file to set YOUR contact details, prices, bank account and card link, then rebuild the apps.
   All prices are in NGN (Naira). The app shows other currencies by converting them. */
window.BP_LICENSE_CONFIG = {
  defaultCurrency: 'NGN',
  vendor: {
    name: 'Billezz Pro Sales',
    whatsapp: '2348000000000',          // international format, digits only, no +
    phone: '0800 000 0000',
    email: 'sales@example.com',
    pay: 'Ask us for our account details.'   // shown only if no bank details are filled in below
  },
  payment: {
    transfer: {                          // bank transfer (Naira account)
      bankName: 'Your Bank',
      accountName: 'Your Company Ltd',
      accountNumber: '0000000000',
      note: 'Use your Device ID as the payment reference.'
    },
    card: {                              // Visa / Mastercard through a payment gateway (Paystack, Flutterwave, Stripe...)
      brands: ['Visa', 'Mastercard'],
      link: '',                          // one payment page for all plans, e.g. 'https://paystack.shop/pay/billezz'
      links: {                           // optional: a different link per plan and period (overrides "link")
        // pro: { m1: '', m6: '', y1: '' }, premium: { m1: '', m6: '', y1: '' }, max: { m1: '', m6: '', y1: '' }
      }
    }
  },
  server: {                              // your Billezz server (see BillezzPro-Server). Leave url empty to turn online payment and cloud backup off
    url: '',                             // e.g. 'https://license.yourdomain.com'
    flutterwave: false                   // true to also show a Flutterwave button
  },
  periods: { m1: 30, m6: 183, y1: 365 },  // days
  prices: {                                // NGN per period
    pro:     { m1: 4000, m6: 22000, y1: 45000 },
    premium: { m1: 6000, m6: 33000, y1: 65000 },
    max:     { m1: 8000, m6: 44000, y1: 85000 }
  },
  /* rate = how much of that currency equals 1 NGN. Used offline; replaced by live rates when the device is online.
     dec = decimals shown. Add or remove currencies freely. */
  currencies: [
    { code: 'NGN', symbol: '₦',   name: 'Nigerian Naira',        rate: 1,       dec: 0 },
    { code: 'USD', symbol: '$',        name: 'US Dollar',             rate: 0.00067, dec: 2 },
    { code: 'GBP', symbol: '£',   name: 'British Pound',         rate: 0.00051, dec: 2 },
    { code: 'EUR', symbol: '€',   name: 'Euro',                  rate: 0.00058, dec: 2 },
    { code: 'CAD', symbol: 'CA$',      name: 'Canadian Dollar',       rate: 0.00093, dec: 2 },
    { code: 'AUD', symbol: 'A$',       name: 'Australian Dollar',     rate: 0.00103, dec: 2 },
    { code: 'GHS', symbol: 'GH₵', name: 'Ghanaian Cedi',         rate: 0.0073,  dec: 2 },
    { code: 'KES', symbol: 'KSh',      name: 'Kenyan Shilling',       rate: 0.086,   dec: 0 },
    { code: 'ZAR', symbol: 'R',        name: 'South African Rand',    rate: 0.0116,  dec: 2 },
    { code: 'XOF', symbol: 'CFA',      name: 'West African CFA Franc', rate: 0.38,   dec: 0 },
    { code: 'AED', symbol: 'AED',      name: 'UAE Dirham',            rate: 0.00246, dec: 2 },
    { code: 'INR', symbol: '₹',   name: 'Indian Rupee',          rate: 0.056,   dec: 0 },
    { code: 'CNY', symbol: 'CN¥', name: 'Chinese Yuan',          rate: 0.0048,  dec: 2 }
  ]
};
