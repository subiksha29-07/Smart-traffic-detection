export const rules = {
  password:      { pattern: /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[@$!%*?&#])[A-Za-z\d@$!%*?&#]{6,}$/, message: 'Min 6 chars · 1 uppercase · 1 number · 1 special char' },
  phone:         { pattern: /^[0-9]{10}$/,  message: 'Phone must be exactly 10 digits' },
  aadhaar:       { pattern: /^[0-9]{12}$/,  message: 'Aadhaar must be exactly 12 digits' },
  vehicleNumber: { pattern: /^[A-Z]{2}-\d{2}-[A-Z]{2}-\d{4}$/, message: 'Format: TN-00-XX-0000' },
  email:         { pattern: /^[^\s@]+@[^\s@]+\.[^\s@]+$/, message: 'Enter a valid email' },
}

export function validate(field, value) {
  const rule = rules[field]
  if (!rule) return null
  return rule.pattern.test(value) ? null : rule.message
}
