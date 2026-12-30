const modes = {
  咨询: 'CONSULT',
  协作: 'COLLABORATE',
  自治: 'AUTONOMOUS',
  评审: 'REVIEW',
}

export const participation = (label) => modes[label] || modes.协作
export const participationLabel = (code) => Object.keys(modes).find((label) => modes[label] === code)
